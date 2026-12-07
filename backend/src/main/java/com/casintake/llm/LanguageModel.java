package com.casintake.llm;

/**
 * Single-method abstraction over the language model provider.
 * The three implementations are {@code GeminiLanguageModel} for live calls,
 * {@code RecordingLanguageModel} (a decorator that also persists each exchange to a fixture),
 * and {@code ReplayLanguageModel} that reads those fixtures with no network access.
 */
public interface LanguageModel {

    ModelResponse complete(ModelRequest request);
}
