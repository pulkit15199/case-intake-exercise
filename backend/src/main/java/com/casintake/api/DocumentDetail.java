package com.casintake.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.JsonNode;

/**
 * Response for {@code GET /api/documents/{id}}.
 * {@code text} is the document exactly as stored (UTF-8, no newline translation).
 * {@code extraction} is the raw pipeline output JSON, or {@code null} when no
 * output file exists yet.
 * {@code offsetNote} explains that provenance offsets count Unicode code points.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record DocumentDetail(
        String id,
        String text,
        String offsetNote,
        JsonNode extraction) {}
