package com.casintake;

import com.casintake.catalog.CatalogTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * Smoke test: verifies the full Spring context assembles without errors.
 *
 * <p>{@code @DynamicPropertySource} points {@code catalog.path} at the same real
 * {@code field_catalog.json} the unit tests use, so there is no stale test-resource
 * copy to maintain.  {@link CatalogTestSupport#REAL_CATALOG} resolves the path at
 * class-load time and fails fast if the file cannot be found.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class CaseIntakeApplicationTests {

    @DynamicPropertySource
    static void catalogPath(DynamicPropertyRegistry registry) {
        registry.add("catalog.path", () -> CatalogTestSupport.REAL_CATALOG.toString());
    }

    @Test
    void contextLoads() {
        // passes if the Spring context assembles without exceptions
    }
}
