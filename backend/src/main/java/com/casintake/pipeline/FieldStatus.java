package com.casintake.pipeline;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * The three possible statuses for an extracted field, as defined in the extraction schema.
 * {@link #wireValue()} returns the lowercase JSON string; {@link #fromWireValue} parses it back.
 * {@code @JsonValue} / {@code @JsonCreator} mean Jackson serialises and deserialises this enum
 * using the wire value without any extra configuration.
 */
public enum FieldStatus {

    EXTRACTED("extracted"),
    UNKNOWN("unknown"),
    CONFLICT("conflict");

    private final String wireValue;

    FieldStatus(String wireValue) {
        this.wireValue = wireValue;
    }

    /** The lowercase JSON value used in the response schema and output files. */
    @JsonValue
    public String wireValue() {
        return wireValue;
    }

    /**
     * Returns the matching constant, or {@code null} if {@code s} is not one of the
     * three known wire values.  {@code null} input also returns {@code null}.
     */
    @JsonCreator
    public static FieldStatus fromWireValue(String s) {
        if (s == null) return null;
        for (FieldStatus fs : values()) {
            if (fs.wireValue.equals(s)) return fs;
        }
        return null;
    }
}
