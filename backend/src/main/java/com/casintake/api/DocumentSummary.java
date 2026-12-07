package com.casintake.api;

import java.util.List;

/**
 * One entry in the {@code GET /api/documents} list.
 * {@code title} is the document's subject line or first non-empty line.
 * {@code caseCount} is 0 and {@code flags} includes {@code "no_output_file"}
 * when no extraction output exists yet.
 */
public record DocumentSummary(String id, String title, int caseCount, List<String> flags) {}
