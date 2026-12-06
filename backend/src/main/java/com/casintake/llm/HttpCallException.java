package com.casintake.llm;

import java.time.Duration;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Thrown by {@link GeminiLanguageModel} when the API returns a non-200 status.
 * Carries enough information for {@link RetryingLanguageModel} to decide whether to retry.
 *
 * <p><b>Daily vs per-minute quota:</b> both are HTTP 429 with
 * {@code RESOURCE_EXHAUSTED} in the body, but only per-minute limits are retryable.
 * {@link #isDailyQuota()} distinguishes them by looking for {@code "perday"} or
 * {@code "per_day"} in the quota {@code id} or {@code metric} inside the error body —
 * these are the only keywords present in Gemini's daily-limit error metadata but absent
 * from its per-minute-limit metadata.
 *
 * <p><b>Retry delay:</b> the response may carry the requested wait time either in the
 * HTTP {@code Retry-After} header (seconds as an integer) or in the JSON body as
 * {@code "retryDelay":"30s"} inside a {@code RetryInfo} detail object.  The header
 * takes precedence; if absent, the body is parsed.
 */
public class HttpCallException extends RuntimeException {

    private static final Pattern RETRY_DELAY_PATTERN =
            Pattern.compile("\"retryDelay\"\\s*:\\s*\"(\\d+)(?:\\.\\d+)?s\"");

    private final int statusCode;
    private final String responseBody;
    private final Duration retryAfter;

    public HttpCallException(int statusCode, String responseBody, Duration retryAfterHeader) {
        super("HTTP " + statusCode + ": " + abbreviate(responseBody));
        this.statusCode   = statusCode;
        this.responseBody = responseBody;
        // Prefer the Retry-After header; fall back to the retryDelay in the JSON body
        this.retryAfter   = retryAfterHeader != null ? retryAfterHeader
                                                      : parseBodyRetryDelay(responseBody);
    }

    /** Constructor when the {@code Retry-After} header was absent. */
    public HttpCallException(int statusCode, String responseBody) {
        this(statusCode, responseBody, null);
    }

    public int statusCode()      { return statusCode; }
    public String responseBody() { return responseBody; }

    /**
     * True when the error warrants a retry: 429 that is <em>not</em> a daily quota,
     * or any 5xx.
     */
    public boolean isRetryable() {
        return !isDailyQuota() && (statusCode == 429 || (statusCode >= 500 && statusCode < 600));
    }

    /**
     * True when the 429 signals daily free-tier exhaustion.
     * The check looks for the string {@code "perday"} or {@code "per_day"} anywhere in
     * the response body (case-insensitive).  Gemini includes this in the quota {@code id}
     * and {@code metric} fields (e.g. {@code GenerateContentFreeRequestsPerDay},
     * {@code ...requests_per_day_per_project...}) for daily limits, but not for
     * per-minute rate limits whose metric contains only {@code "per_minute"}.
     * A daily-quota error is not retryable — retrying would use the same quota.
     */
    public boolean isDailyQuota() {
        if (statusCode != 429 || responseBody == null) return false;
        String lower = responseBody.toLowerCase();
        return lower.contains("perday") || lower.contains("per_day");
    }

    /**
     * The recommended wait time, from the {@code Retry-After} header or the
     * {@code retryDelay} field in the response body, whichever is available.
     */
    public Optional<Duration> retryAfter() {
        return Optional.ofNullable(retryAfter);
    }

    // ── body parsing ──────────────────────────────────────────────────────────

    private static Duration parseBodyRetryDelay(String body) {
        if (body == null) return null;
        Matcher m = RETRY_DELAY_PATTERN.matcher(body);
        return m.find() ? Duration.ofSeconds(Long.parseLong(m.group(1))) : null;
    }

    private static String abbreviate(String s) {
        if (s == null) return "";
        return s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }
}
