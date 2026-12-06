package com.casintake.llm;

/**
 * The raw output from one language model call.
 * {@code text} is the full response body exactly as the model returned it, before any
 * JSON parsing or validation.
 * {@code model} identifies the provider and model, e.g. {@code gemini/gemini-1.5-pro}.
 * {@code promptTokenCount} and {@code candidateTokenCount} are populated by
 * {@link GeminiLanguageModel} from the {@code usageMetadata} field; they are {@code null}
 * in test stubs and replay responses that do not carry token information.
 */
public record ModelResponse(
        String text,
        String model,
        Integer promptTokenCount,
        Integer candidateTokenCount) {

    /**
     * Convenience constructor for contexts where token counts are not available,
     * such as test stubs, {@link RecordingLanguageModel}, and {@link ReplayLanguageModel}.
     */
    public ModelResponse(String text, String model) {
        this(text, model, null, null);
    }
}
