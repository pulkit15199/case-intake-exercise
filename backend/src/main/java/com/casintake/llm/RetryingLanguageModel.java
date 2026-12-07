package com.casintake.llm;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.UncheckedIOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * A {@link LanguageModel} decorator that adds two cross-cutting concerns:
 * <ol>
 *   <li><b>Throttling</b> — a sliding-window token bucket limits calls to
 *       {@code requestsPerMinute}; excess calls sleep until capacity is available.</li>
 *   <li><b>Retry with backoff</b> — HTTP 429 (excluding daily-quota exhaustion) and
 *       any 5xx are retried up to {@code maxAttempts} times with exponential backoff
 *       and ±25 % jitter.  A {@code Retry-After} header overrides the computed delay.
 *       A daily-quota 429 is not retried; it rethrows immediately so the caller can
 *       fail the document with a clear message.</li>
 * </ol>
 * Per-attempt elapsed time and retry count are logged at WARN level and carried back
 * in {@link ModelResponse#retryCount()} so the pipeline can include them in its output.
 * {@code clock} and {@code sleeper} are injected so tests can run at full speed.
 * Set {@code requestsPerMinute ≤ 0} to disable throttling.
 */
public class RetryingLanguageModel implements LanguageModel {

    private static final Logger log = LoggerFactory.getLogger(RetryingLanguageModel.class);

    private final LanguageModel delegate;
    private final int maxAttempts;
    private final int requestsPerMinute;
    private final Clock clock;
    private final Consumer<Duration> sleeper;
    private final Deque<Instant> recentRequests = new ArrayDeque<>();

    public RetryingLanguageModel(
            LanguageModel delegate,
            int maxAttempts,
            int requestsPerMinute,
            Clock clock,
            Consumer<Duration> sleeper) {
        this.delegate          = delegate;
        this.maxAttempts       = maxAttempts;
        this.requestsPerMinute = requestsPerMinute;
        this.clock             = clock;
        this.sleeper           = sleeper;
    }

    @Override
    public ModelResponse complete(ModelRequest request) {
        throttle();
        for (int attempt = 1; ; attempt++) {
            long attemptStart = System.currentTimeMillis();
            try {
                ModelResponse resp = delegate.complete(request);
                long ms      = System.currentTimeMillis() - attemptStart;
                int  retries = attempt - 1;
                log.debug("[{}/{}] attempt {} succeeded in {}ms",
                        request.documentId(), request.purpose(), attempt, ms);
                // Stamp the retry count so the pipeline can log it next to elapsed time
                return retries > 0 ? withRetryCount(resp, retries) : resp;

            } catch (HttpCallException e) {
                if (e.isDailyQuota()) throw e;
                if (!e.isRetryable() || attempt >= maxAttempts) throw e;
                Duration delay = e.retryAfter().orElse(exponentialBackoff(attempt));
                log.warn("[{}/{}] attempt {} failed (HTTP {}); retrying in {}ms (retry {}/{})",
                        request.documentId(), request.purpose(), attempt,
                        e.statusCode(), delay.toMillis(), attempt, maxAttempts - 1);
                sleeper.accept(delay);

            } catch (UncheckedIOException e) {
                if (attempt >= maxAttempts) throw e;
                Duration delay = exponentialBackoff(attempt);
                log.warn("[{}/{}] attempt {} failed (I/O: {}); retrying in {}ms (retry {}/{})",
                        request.documentId(), request.purpose(), attempt,
                        e.getMessage(), delay.toMillis(), attempt, maxAttempts - 1);
                sleeper.accept(delay);
            }
        }
    }

    // ── throttle ─────────────────────────────────────────────────────────────

    private void throttle() {
        if (requestsPerMinute <= 0) return;
        Instant now    = clock.instant();
        Instant cutoff = now.minus(Duration.ofSeconds(60));
        while (!recentRequests.isEmpty() && !recentRequests.peekFirst().isAfter(cutoff)) {
            recentRequests.pollFirst();
        }
        if (recentRequests.size() >= requestsPerMinute) {
            Instant oldest    = recentRequests.peekFirst();
            Instant waitUntil = oldest.plus(Duration.ofSeconds(60)).plusMillis(1);
            Duration wait     = Duration.between(now, waitUntil);
            if (!wait.isNegative() && !wait.isZero()) {
                sleeper.accept(wait);
            }
        }
        recentRequests.addLast(clock.instant());
    }

    // ── backoff ───────────────────────────────────────────────────────────────

    private static Duration exponentialBackoff(int attempt) {
        long baseMs  = Math.min(32_000L, 1000L * (1L << (attempt - 1)));
        double ratio = ThreadLocalRandom.current().nextDouble() * 0.5 - 0.25;
        return Duration.ofMillis(Math.max(100, (long) (baseMs * (1 + ratio))));
    }

    private static ModelResponse withRetryCount(ModelResponse r, int retries) {
        return new ModelResponse(r.text(), r.model(), r.promptTokenCount(),
                r.candidateTokenCount(), r.thoughtsTokenCount(),
                r.totalTokenCount(), retries);
    }
}
