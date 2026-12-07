package com.casintake.pipeline;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.List;

/**
 * A fully assembled field result ready to be written to {@code out/}.
 * For {@code UNKNOWN} and {@code CONFLICT} statuses, {@code value}, {@code confidence} and
 * {@code provenance} are null/empty; {@code CONFLICT} preserves the model's {@code note}.
 */
public record AssembledField(
        FieldStatus status,
        JsonNode value,
        String confidence,
        List<Provenance> provenance,
        String note) {

    public AssembledField {
        provenance = provenance != null ? List.copyOf(provenance) : List.of();
    }
}
