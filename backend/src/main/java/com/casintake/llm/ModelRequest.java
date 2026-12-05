package com.casintake.llm;

/**
 * Everything the pipeline sends to the language model for one call.
 * This record is the full content of the request; it deliberately does not hold
 * HTTP headers or the API key — those are added by {@code GeminiLanguageModel} at
 * call time and are never persisted in fixtures.
 *
 * <p>{@code responseSchema} is optional and may be {@code null}.  When present it
 * carries the JSON schema string the model should use to structure its output.
 *
 * <p>{@code documentId} becomes a directory name on disk (see {@link RecordingLanguageModel}).
 * The compact constructor rejects blank ids and ids that contain {@code /}, {@code \}, or
 * {@code ..} to prevent path traversal and broken fixture paths.
 */
public record ModelRequest(
        String documentId,
        Purpose purpose,
        String systemInstruction,
        String userContent,
        String responseSchema) {

    public ModelRequest {
        if (documentId == null || documentId.isBlank()) {
            throw new IllegalArgumentException("documentId must not be blank");
        }
        if (documentId.contains("/") || documentId.contains("\\") || documentId.contains("..")) {
            throw new IllegalArgumentException(
                    "documentId must not contain /, \\ or ..: \"" + documentId + "\"");
        }
    }
}
