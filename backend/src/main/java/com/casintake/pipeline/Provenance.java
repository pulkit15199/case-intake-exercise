package com.casintake.pipeline;

/**
 * The location of one quote that supports an extracted field value.
 * {@code quote} is the actual text slice from the document (never the model's wording),
 * {@code start} and {@code end} are Unicode code-point offsets matching the convention of
 * {@code tools/check.py}: 0-based, end exclusive.
 */
public record Provenance(String quote, int start, int end) {}
