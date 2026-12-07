package com.casintake.llm;

/**
 * The raw output from one language model call.
 * {@code text} is the full response body before any JSON parsing or validation.
 * {@code model} identifies the provider and model, e.g. {@code google/gemini-3.8-flash}.
 * Token-count fields come from the response's {@code usageMetadata} and are {@code null}
 * in test stubs and replay responses.
 * {@code retryCount} is the number of times {@link RetryingLanguageModel} had to retry
 * before this response was returned (0 on a first-attempt success).
 */
public record ModelResponse(
        String text,
        String model,
        Integer promptTokenCount,
        Integer candidateTokenCount,
        Integer thoughtsTokenCount,
        Integer totalTokenCount,
        int retryCount) {

    /**
     * Convenience constructor for contexts where token counts and retry count are not
     * available: test stubs, {@link RecordingLanguageModel}, {@link ReplayLanguageModel}.
     */
    public ModelResponse(String text, String model) {
        this(text, model, null, null, null, null, 0);
    }
}
