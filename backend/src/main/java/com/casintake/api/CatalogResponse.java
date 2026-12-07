package com.casintake.api;

import com.casintake.catalog.FieldCatalog;
import com.casintake.catalog.FieldOption;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.util.List;

/**
 * API response for {@code GET /api/catalog}.
 * Converts the internal {@link FieldCatalog} domain record to a camelCase JSON
 * shape; avoids the snake_case field names that {@code @JsonProperty} on the
 * internal record would otherwise produce.
 */
public record CatalogResponse(
        String catalogVersion,
        List<String> confidenceLevels,
        List<SectionDto> sections,
        List<FieldDto> fields,
        String offsetNote) {

    static final String OFFSET_NOTE =
            "Provenance start/end offsets in document outputs count Unicode code points, "
            + "not Java char indexes. The UI must convert code-point offsets to char "
            + "indexes (e.g. via codePointCount) before slicing the document text string.";

    // ── nested DTOs ───────────────────────────────────────────────────────────

    public record SectionDto(String id, String label) {}

    public record OptionDto(String code, String label) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record ValidationDto(String pattern, Double min, Double max) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record FieldDto(
            String id,
            String label,
            String section,
            String type,
            List<OptionDto> options,
            ValidationDto validation,
            String guidance) {}

    // ── factory ───────────────────────────────────────────────────────────────

    public static CatalogResponse from(FieldCatalog catalog) {
        List<SectionDto> sections = catalog.sections().stream()
                .map(s -> new SectionDto(s.id(), s.label()))
                .toList();

        List<FieldDto> fields = catalog.fields().stream()
                .map(f -> new FieldDto(
                        f.id(),
                        f.label(),
                        f.section(),
                        f.type().wireValue(),
                        f.options().stream()
                                .map(o -> new OptionDto(o.code(), o.label()))
                                .toList(),
                        f.validation() == null ? null : new ValidationDto(
                                f.validation().pattern(),
                                f.validation().min(),
                                f.validation().max()),
                        f.guidance()))
                .toList();

        return new CatalogResponse(
                catalog.catalogVersion(),
                catalog.confidenceLevels(),
                sections,
                fields,
                OFFSET_NOTE);
    }
}
