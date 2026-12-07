package com.casintake.api;

/** Thrown when the supplied document id does not match the allowed pattern. */
public class InvalidDocumentIdException extends RuntimeException {
    public InvalidDocumentIdException(String message) { super(message); }
}
