package com.casintake.pipeline;

/**
 * A span within a document expressed as Unicode code-point offsets (0-based, end exclusive).
 * Code-point offsets differ from Java char (UTF-16) indexes for documents that contain
 * characters outside the Basic Multilingual Plane (emoji, rare scripts).
 * The checker in tools/check.py uses the same code-point convention.
 */
public record Location(int start, int end) {}
