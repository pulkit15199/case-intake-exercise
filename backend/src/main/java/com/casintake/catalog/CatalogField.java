package com.casintake.catalog;

import java.util.List;

/**
 * The full definition of one extractable field as declared in field_catalog.json.
 * The compact constructor normalises a missing options list to an empty list so callers
 * never need a null check; all other optional components (validation, guidance) may be null.
 */
public record CatalogField(
        String id,
        String label,
        String section,
        FieldType type,
        List<FieldOption> options,
        FieldValidation validation,
        String guidance) {

    public CatalogField {
        // fields with no options (e.g. string, date) omit the array in JSON → normalize to []
        options = (options != null) ? List.copyOf(options) : List.of();
    }
}
