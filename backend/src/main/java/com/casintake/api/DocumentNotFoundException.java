package com.casintake.api;

/** Thrown when a document id is structurally valid but no matching file exists. */
public class DocumentNotFoundException extends RuntimeException {
    public DocumentNotFoundException(String message) { super(message); }
}
