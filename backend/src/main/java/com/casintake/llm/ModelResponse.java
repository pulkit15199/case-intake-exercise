package com.casintake.llm;

/**
 * The raw output from one language model call.
 * {@code text} is the full response body exactly as the model returned it, before any
 * JSON parsing or validation.
 * {@code model} identifies the provider and model, e.g. {@code google/gemini-3.8-flash}.
 * Token-count fields are populated by {@link GeminiLanguageModel} from the response's
 * {@code usageMetadata}; they are {@code null} in test stubs and replay responses.
 */
public record ModelResponse(
        String text,
        String model,
        Integer promptTokenCount,
        Integer candidateTokenCount,
        Integer thoughtsTokenCount,
        Integer totalTokenCount) {

    /**
     * Convenience constructor for contexts where token counts are not available,
     * such as test stubs, {@link RecordingLanguageModel}, and {@link ReplayLanguageModel}.
     */
    public ModelResponse(String text, String model) {
        this(text, model, null, null, null, null);
    }
}
