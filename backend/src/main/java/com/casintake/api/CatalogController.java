package com.casintake.api;

import com.casintake.catalog.FieldCatalog;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * {@code GET /api/catalog} — returns the field catalog as the UI needs it.
 * Injects the {@link FieldCatalog} Spring bean that {@code CatalogConfig}
 * already loaded at startup, so the file is never read twice.
 */
@RestController
@RequestMapping("/api/catalog")
public class CatalogController {

    @Autowired FieldCatalog catalog;

    @GetMapping
    public CatalogResponse getCatalog() {
        return CatalogResponse.from(catalog);
    }
}
