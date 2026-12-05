package com.casintake.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Reads field_catalog.json from a filesystem path and deserialises it into a {@link FieldCatalog}.
 * This is a plain class with no Spring annotations so it can be constructed and tested in
 * isolation; {@link CatalogConfig} creates the Spring bean by calling {@code load(Path)}.
 */
public class CatalogLoader {

    private final ObjectMapper mapper;

    public CatalogLoader(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Loads and validates the catalog at {@code path}.
     *
     * @throws IOException              if the file cannot be read or is not valid JSON
     * @throws IllegalArgumentException if the catalog has no version or no fields
     */
    public FieldCatalog load(Path path) throws IOException {
        FieldCatalog catalog = mapper.readValue(path.toFile(), FieldCatalog.class);
        if (catalog.catalogVersion() == null || catalog.catalogVersion().isBlank()) {
            throw new IllegalArgumentException(
                    "Catalog at " + path + " is missing catalog_version");
        }
        if (catalog.fields().isEmpty()) {
            throw new IllegalArgumentException(
                    "Catalog at " + path + " defines no fields");
        }
        return catalog;
    }
}
