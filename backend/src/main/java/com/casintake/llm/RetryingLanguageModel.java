package com.casintake.llm;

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
 * {@code clock} and {@code sleeper} are injected so tests can run at full speed
 * without wall-clock waits.  Set {@code requestsPerMinute ≤ 0} to disable throttling.
 */
public class RetryingLanguageModel implements LanguageModel {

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
            try {
                return delegate.complete(request);
            } catch (HttpCallException e) {
                if (e.isDailyQuota()) throw e; // non-retryable, fail immediately
                if (!e.isRetryable() || attempt >= maxAttempts) throw e;
                Duration delay = e.retryAfter().orElse(exponentialBackoff(attempt));
                sleeper.accept(delay);
            } catch (UncheckedIOException e) {
                if (attempt >= maxAttempts) throw e;
                sleeper.accept(exponentialBackoff(attempt));
            }
        }
    }

    // ── throttle ─────────────────────────────────────────────────────────────

    private void throttle() {
        if (requestsPerMinute <= 0) return;

        Instant now     = clock.instant();
        Instant cutoff  = now.minus(Duration.ofSeconds(60));

        // Expire requests outside the window
        while (!recentRequests.isEmpty() && !recentRequests.peekFirst().isAfter(cutoff)) {
            recentRequests.pollFirst();
        }

        // If the window is full, wait until the oldest request ages out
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
        // 1 s, 2 s, 4 s, … capped, with ±25 % uniform jitter
        long baseMs  = Math.min(32_000L, 1000L * (1L << (attempt - 1)));
        double ratio = ThreadLocalRandom.current().nextDouble() * 0.5 - 0.25; // −0.25..+0.25
        return Duration.ofMillis(Math.max(100, (long) (baseMs * (1 + ratio))));
    }
}
