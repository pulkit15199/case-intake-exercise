package com.casintake.pipeline;

import java.util.Map;

/**
 * A fully assembled case with every catalog field present, keyed by field id.
 * Fields the model omitted appear as {@code UNKNOWN} with an explanatory note.
 */
public record AssembledCase(
        int caseIndex,
        String label,
        Map<String, AssembledField> fields) {

    public AssembledCase {
        fields = fields != null ? Map.copyOf(fields) : Map.of();
    }
}
