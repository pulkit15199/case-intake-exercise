package com.casintake.llm;

/**
 * The raw output from one language model call.
 * {@code text} is the full response body exactly as the model returned it, before any
 * JSON parsing or validation — the pipeline's response parser works on this string.
 * {@code model} identifies the provider and model, e.g. {@code gemini/gemini-1.5-pro}.
 */
public record ModelResponse(String text, String model) {}
