package com.casintake.catalog;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * The root object of field_catalog.json: a versioned, immutable catalog of sections,
 * fields, and the allowed confidence levels.
 *
 * <p>{@code confidenceLevels} is loaded from the catalog so that the pipeline and
 * validator never hard-code the strings "high"/"medium"/"low" — they read them from
 * {@link #confidenceLevels()} instead.  This follows the same principle as field ids:
 * the catalog is the single source of truth.
 *
 * <p>{@code @JsonIgnoreProperties} drops top-level keys we do not model
 * ({@code description}, {@code statuses}) without failing.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FieldCatalog(
        @JsonProperty("catalog_version")   String catalogVersion,
        @JsonProperty("confidence_levels") List<String> confidenceLevels,
        List<CatalogSection> sections,
        List<CatalogField> fields) {

    public FieldCatalog {
        confidenceLevels = List.copyOf(confidenceLevels != null ? confidenceLevels : List.of());
        sections         = List.copyOf(sections         != null ? sections         : List.of());
        fields           = List.copyOf(fields           != null ? fields           : List.of());
    }

    /** Returns the field with the given id, or empty if it is not in this catalog. */
    public Optional<CatalogField> field(String id) {
        return fields.stream().filter(f -> f.id().equals(id)).findFirst();
    }

    /**
     * Returns all fields keyed by id.
     * Builds a new map each call; with 16 fields the cost is negligible and the caller
     * gets an independent copy it can safely mutate.
     */
    public Map<String, CatalogField> fieldIndex() {
        return fields.stream().collect(Collectors.toMap(CatalogField::id, f -> f));
    }
}
