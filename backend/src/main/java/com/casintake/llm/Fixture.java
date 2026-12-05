package com.casintake.llm;

/**
 * The on-disk format for a recorded model exchange: the full request and the raw response.
 * Package-private because it is purely a serialization detail — callers work with
 * {@link ModelRequest} and {@link ModelResponse} directly and never see this record.
 */
record Fixture(ModelRequest request, ModelResponse response) {}
