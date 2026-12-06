package com.casintake.api;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Allows the Vite dev server (or a configured production origin) to call
 * {@code /api/**} endpoints from the browser.
 * The allowed origin is read from {@code api.cors-origin} so it can be
 * overridden without touching this class.
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

    @Autowired ApiProperties props;

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(props.getCorsOrigin())
                .allowedMethods("GET", "HEAD", "OPTIONS")
                .allowedHeaders("*")
                .maxAge(3600);
    }
}
