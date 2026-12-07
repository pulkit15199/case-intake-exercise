package com.casintake.pipeline;

import java.util.List;

/**
 * The fully assembled extraction output for one source document, ready to be written to
 * {@code out/<documentId>.json} by {@link OutputWriter}.
 */
public record AssembledDocument(
        String documentId,
        String catalogVersion,
        String model,
        List<String> flags,
        List<AssembledCase> cases) {

    public AssembledDocument {
        flags = flags != null ? List.copyOf(flags) : List.of();
        cases = cases != null ? List.copyOf(cases) : List.of();
    }
}
