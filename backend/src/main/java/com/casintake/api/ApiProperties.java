package com.casintake.api;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Configuration properties for the REST API layer.
 * Paths default to the same layout used by the pipeline runner so a single
 * working-directory convention covers both modes.
 */
@Component
@ConfigurationProperties(prefix = "api")
public class ApiProperties {

    /** Directory that contains the source {@code .txt} documents. */
    private String documentsPath = "../documents";

    /** Directory that contains the pipeline output {@code <id>.json} files. */
    private String outPath = "../out";

    /**
     * Origin allowed for CORS requests (Vite dev server by default).
     * Override with the production front-end origin before deploying.
     */
    private String corsOrigin = "http://localhost:5173";

    public String getDocumentsPath() { return documentsPath; }
    public String getOutPath()        { return outPath; }
    public String getCorsOrigin()     { return corsOrigin; }

    public void setDocumentsPath(String documentsPath) { this.documentsPath = documentsPath; }
    public void setOutPath(String outPath)              { this.outPath = outPath; }
    public void setCorsOrigin(String corsOrigin)        { this.corsOrigin = corsOrigin; }
}
