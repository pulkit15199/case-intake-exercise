package com.casintake.catalog;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Shared path for tests that load the real field_catalog.json from disk.
 *
 * <p>Maven runs tests with {@code backend/} as the working directory, so
 * {@code ../catalog/field_catalog.json} resolves to the catalog that sits as a
 * sibling of {@code backend/} — the layout required by structure.md.
 *
 * <p>Using the real file (rather than a test-resource copy) means tests always
 * reflect the catalog the pipeline will actually use at runtime.
 */
public final class CatalogTestSupport {

    /** Resolved once at class-load time; fails fast with a clear message if the file is missing. */
    public static final Path REAL_CATALOG = findCatalog();

    private CatalogTestSupport() {}

    static Path findCatalog() {
        Path path = Path.of("../catalog/field_catalog.json");
        if (Files.exists(path)) return path;
        throw new IllegalStateException(
                "Cannot find field_catalog.json at "
                        + path.toAbsolutePath().normalize()
                        + ". Run tests from backend/ and ensure catalog/ is a sibling of backend/.");
    }
}
