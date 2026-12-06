package com.casintake.catalog;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * The seven field types defined in the catalog.
 * Each constant carries a @JsonProperty so Jackson maps the lowercase catalog
 * strings (e.g. "coded_multi") to the right enum value without any ObjectMapper config.
 */
public enum FieldType {
    @JsonProperty("string")      STRING,
    @JsonProperty("integer")     INTEGER,
    @JsonProperty("number")      NUMBER,
    @JsonProperty("date")        DATE,
    @JsonProperty("coded")       CODED,
    @JsonProperty("coded_multi") CODED_MULTI,
    @JsonProperty("string_list") STRING_LIST;

    /** The lowercase JSON wire value, e.g. {@code "coded_multi"}. */
    public String wireValue() {
        return name().toLowerCase();
    }
}
