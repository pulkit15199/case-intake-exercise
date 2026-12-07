package com.casintake.catalog;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.nio.file.Path;

/**
 * Exposes the loaded {@link FieldCatalog} as a singleton Spring bean.
 * The catalog path defaults to {@code ../catalog/field_catalog.json} (relative to the backend/
 * working directory) and can be overridden via {@code catalog.path} in application.properties
 * or as an environment variable for tests and CI.
 *
 * <p>Spring's auto-configured {@code ObjectMapper} (registered by {@code JacksonAutoConfiguration}
 * via {@code spring-boot-starter-web → spring-boot-starter-json}) is injected here so the
 * catalog is deserialised with the same Jackson instance used everywhere else in the application.
 * That instance includes {@code JavaTimeModule} (ISO date parsing) and {@code ParameterNamesModule}
 * (lets Jackson deserialise records via their canonical constructor without {@code @JsonCreator}).
 *
 * <p>Note: the auto-configured mapper does <em>not</em> apply a snake_case naming strategy.
 * It uses Jackson's default {@code LOWER_CAMEL_CASE}, meaning JSON key {@code "catalogVersion"}
 * would map to Java parameter {@code catalogVersion} — which is not what the catalog uses.
 * The {@code @JsonProperty} annotations on {@link FieldCatalog}'s components (e.g.
 * {@code @JsonProperty("catalog_version")}) are therefore the only thing that maps the
 * snake_case JSON keys to camelCase Java names.  Remove one and that field silently becomes null.
 */
@Configuration
public class CatalogConfig {

    @Bean
    public FieldCatalog fieldCatalog(
            @Value("${catalog.path:../catalog/field_catalog.json}") String path,
            ObjectMapper mapper) throws IOException {
        return new CatalogLoader(mapper).load(Path.of(path));
    }
}
