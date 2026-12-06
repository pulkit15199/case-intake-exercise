package com.casintake.api;

/**
 * Uniform JSON error body returned for all API failures.
 * Never includes a stack trace or internal class names.
 */
public record ApiError(int status, String error, String message, String path) {}
