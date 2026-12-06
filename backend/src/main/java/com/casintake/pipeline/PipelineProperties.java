package com.casintake.pipeline;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Spring Boot configuration properties for the pipeline runner.
 * All values can be overridden at runtime by passing {@code --option value} flags
 * to the application; these defaults apply when the flags are absent.
 */
@Component
@ConfigurationProperties(prefix = "pipeline")
public class PipelineProperties {

    private String mode        = "replay";
    private String catalog     = "../catalog/field_catalog.json";
    private String documents   = "../documents";
    private String fixtures    = "../fixtures";
    private String out         = "../out";
    private int    maxAttempts = 5;

    public String getMode()        { return mode; }
    public String getCatalog()     { return catalog; }
    public String getDocuments()   { return documents; }
    public String getFixtures()    { return fixtures; }
    public String getOut()         { return out; }
    public int    getMaxAttempts() { return maxAttempts; }

    public void setMode(String mode)               { this.mode = mode; }
    public void setCatalog(String catalog)         { this.catalog = catalog; }
    public void setDocuments(String documents)     { this.documents = documents; }
    public void setFixtures(String fixtures)       { this.fixtures = fixtures; }
    public void setOut(String out)                 { this.out = out; }
    public void setMaxAttempts(int maxAttempts)    { this.maxAttempts = maxAttempts; }
}
