package com.casintake.pipeline;

import java.util.Map;

/**
 * The parsed result for one patient case, keyed by catalog field id.
 * {@code label} is the optional human label the model assigned (e.g. "Mother", "Infant");
 * it may be null when the model did not provide one.
 */
public record CaseResult(
        int caseIndex,
        String label,
        Map<String, FieldResult> fields) {

    public CaseResult {
        fields = fields != null ? Map.copyOf(fields) : Map.of();
    }
}
