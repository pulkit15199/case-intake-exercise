package com.casintake.pipeline;

/**
 * String constants for the document-level flag values written into the {@code flags} array.
 * Using constants instead of inline string literals prevents typos and makes it easy to
 * find every place a flag is set or tested.
 */
public final class Flags {

    public static final String NO_ADVERSE_EVENT   = "no_adverse_event";
    public static final String MULTIPLE_PATIENTS  = "multiple_patients";
    public static final String UNSUPPORTED_FORMAT = "unsupported_format";
    public static final String POSSIBLE_DUPLICATE = "possible_duplicate";

    private Flags() {}
}
