package com.casintake.pipeline;

import java.util.List;

/**
 * The complete parsed output for one source document: document-level flags and zero
 * or more cases.
 * This is the in-memory form; the Writer step serialises it to {@code out/<id>.json}.
 */
public record ExtractionResult(
        List<String> flags,
        List<CaseResult> cases) {

    public ExtractionResult {
        flags = flags != null ? List.copyOf(flags) : List.of();
        cases = cases != null ? List.copyOf(cases) : List.of();
    }
}
