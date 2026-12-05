package com.casintake.pipeline;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * The parsed result for one catalog field within one case, exactly as the model returned it.
 * {@code value} is a raw {@link JsonNode} (nullable when status is {@code unknown} or
 * {@code conflict}) so the type-specific shape is preserved for the Validator step without
 * forcing any conversion here.
 */
public record FieldResult(
        FieldStatus status,
        JsonNode value,
        String confidence,
        List<String> quotes,
        String note) {

    public FieldResult {
        quotes = quotes != null ? List.copyOf(quotes) : List.of();
    }
}
