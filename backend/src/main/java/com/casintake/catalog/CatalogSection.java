package com.casintake.catalog;

/**
 * A logical grouping of fields shown as a section header in the UI, e.g. {id:"patient", label:"Patient"}.
 * Purely presentational; the pipeline never keys behaviour on section ids, only on field ids.
 */
public record CatalogSection(String id, String label) {}
