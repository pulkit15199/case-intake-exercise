package com.casintake.llm;

/**
 * The two call types the pipeline makes to the language model for a single document.
 * The purpose is part of the fixture key so an EXTRACT and a REPAIR exchange for the
 * same document are stored and replayed independently.
 */
public enum Purpose {

    /** Initial call: extract all catalog fields from the document text. */
    EXTRACT,

    /**
     * Repair call: the initial response was not valid JSON; the validation error is
     * appended to the user content and the model is asked to try again.
     */
    REPAIR
}
