package com.casintake.pipeline;

/**
 * Thrown by {@link ResponseParser} when the model's raw text cannot be turned into a
 * structurally valid extraction result: invalid JSON, a missing {@code cases} array,
 * or an unrecognised field status.
 * Checked so the repair step — which catches this exception, appends the error to the
 * request, and retries — cannot accidentally swallow it.
 */
public class ModelResponseException extends Exception {

    public ModelResponseException(String message) {
        super(message);
    }

    public ModelResponseException(String message, Throwable cause) {
        super(message, cause);
    }
}
