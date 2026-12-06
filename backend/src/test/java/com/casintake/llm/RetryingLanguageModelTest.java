package com.casintake.llm;

import org.junit.jupiter.api.Test;

import java.io.UncheckedIOException;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RetryingLanguageModelTest {

    private static final ModelRequest REQ = new ModelRequest(
            "D01", Purpose.EXTRACT, "sys", "user", null);

    private static RetryingLanguageModel retrying(LanguageModel inner, int maxAttempts,
                                                   AtomicLong slept) {
        return new RetryingLanguageModel(inner, maxAttempts, 0,
                Clock.systemUTC(), d -> slept.addAndGet(d.toMillis()));
    }

    // ── fake model ────────────────────────────────────────────────────────────

    static class FakeModel implements LanguageModel {
        private final Deque<Object> queue;
        int calls = 0;

        FakeModel(Object... items) { this.queue = new ArrayDeque<>(Arrays.asList(items)); }

        @Override
        public ModelResponse complete(ModelRequest request) {
            calls++;
            Object next = queue.poll();
            if (next == null) throw new IllegalStateException("no more responses");
            if (next instanceof ModelResponse r) return r;
            if (next instanceof RuntimeException e) throw e;
            throw new IllegalStateException("unexpected: " + next);
        }
    }

    // ── retry tests ───────────────────────────────────────────────────────────

    @Test
    void success_on_first_attempt() {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(new ModelResponse("ok", "m"));
        ModelResponse r = retrying(fake, 3, slept).complete(REQ);
        assertThat(r.text()).isEqualTo("ok");
        assertThat(slept.get()).isEqualTo(0);
    }

    @Test
    void retries_on_429_then_succeeds() {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(
                new HttpCallException(429, "rate limit"),
                new ModelResponse("ok", "m"));
        ModelResponse r = retrying(fake, 3, slept).complete(REQ);
        assertThat(r.text()).isEqualTo("ok");
        assertThat(slept.get()).isGreaterThan(0);
        assertThat(fake.calls).isEqualTo(2);
    }

    @Test
    void retries_on_500() {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(
                new HttpCallException(503, "service unavailable"),
                new ModelResponse("ok", "m"));
        retrying(fake, 3, slept).complete(REQ);
        assertThat(fake.calls).isEqualTo(2);
    }

    @Test
    void exhausts_retries_and_rethrows() {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(
                new HttpCallException(429, "rl"),
                new HttpCallException(429, "rl"),
                new HttpCallException(429, "rl"));
        RetryingLanguageModel retrying = retrying(fake, 3, slept);
        assertThatThrownBy(() -> retrying.complete(REQ))
                .isInstanceOf(HttpCallException.class);
        assertThat(fake.calls).isEqualTo(3);
    }

    @Test
    void daily_quota_not_retried() {
        AtomicLong slept = new AtomicLong();
        // Use a body that contains "per_day" — the new isDailyQuota() check
        FakeModel fake = new FakeModel(
                new HttpCallException(429, PER_DAY_BODY),
                new ModelResponse("ok", "m")); // must not be reached
        assertThatThrownBy(() -> retrying(fake, 3, slept).complete(REQ))
                .isInstanceOf(HttpCallException.class);
        assertThat(fake.calls).isEqualTo(1);  // did not retry
        assertThat(slept.get()).isEqualTo(0);
    }

    @Test
    void honoursRetryAfterHeader() {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(
                new HttpCallException(429, "rl", Duration.ofSeconds(5)),
                new ModelResponse("ok", "m"));
        retrying(fake, 3, slept).complete(REQ);
        // Sleep should be at least 5 s (the Retry-After value), not the default backoff
        assertThat(slept.get()).isGreaterThanOrEqualTo(5000);
    }

    @Test
    void retries_on_unchecked_io_exception() {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(
                new UncheckedIOException("network", new IOException("timeout")),
                new ModelResponse("ok", "m"));
        retrying(fake, 3, slept).complete(REQ);
        assertThat(fake.calls).isEqualTo(2);
    }

    // ── isDailyQuota tests ────────────────────────────────────────────────────

    private static final String PER_MINUTE_BODY = """
            {"error":{"code":429,"status":"RESOURCE_EXHAUSTED","details":[
              {"metadata":{
                "quota_id":"GenerateContentFreeRateLimit",
                "quota_metric":"generativelanguage.googleapis.com/generate_content_free_tier_requests_per_minute_per_project"
              }},
              {"retryDelay":"30s"}
            ]}}
            """;

    private static final String PER_DAY_BODY = """
            {"error":{"code":429,"status":"RESOURCE_EXHAUSTED","details":[
              {"metadata":{
                "quota_id":"GenerateContentFreeRequestsPerDay",
                "quota_metric":"generativelanguage.googleapis.com/generate_content_free_tier_requests_per_day_per_project"
              }}
            ]}}
            """;

    @Test
    void perMinute_429_isRetryable_and_usesBodyRetryDelay() {
        HttpCallException e = new HttpCallException(429, PER_MINUTE_BODY);
        assertThat(e.isDailyQuota()).isFalse();
        assertThat(e.isRetryable()).isTrue();
        // retryDelay:"30s" in the body should be parsed
        assertThat(e.retryAfter()).isPresent();
        assertThat(e.retryAfter().get()).isEqualTo(Duration.ofSeconds(30));
    }

    @Test
    void perDay_429_isNotRetryable() {
        HttpCallException e = new HttpCallException(429, PER_DAY_BODY);
        assertThat(e.isDailyQuota()).isTrue();
        assertThat(e.isRetryable()).isFalse();
        assertThat(e.retryAfter()).isEmpty();
    }

    @Test
    void perDay_429_is_not_retried() {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(
                new HttpCallException(429, PER_DAY_BODY),
                new ModelResponse("ok", "m")); // must NOT be reached
        assertThatThrownBy(() -> retrying(fake, 3, slept).complete(REQ))
                .isInstanceOf(HttpCallException.class);
        assertThat(fake.calls).isEqualTo(1);   // only the first call, no retry
        assertThat(slept.get()).isEqualTo(0);  // no sleep before giving up
    }

}
