package com.casintake.catalog;

/**
 * Optional constraints attached to a catalog field: a regex pattern for string fields
 * and numeric bounds for integer/number fields.
 *
 * <p>{@code min} and {@code max} are {@link Double}, not {@code Integer}.  Dose values
 * such as 0.25 mg or 1.5 mL are valid catalog bounds, and {@code Integer} would silently
 * truncate them to 0 or 1.  {@code Double} represents all small rational numbers that
 * appear in pharmacovigilance validation rules without loss.  {@code BigDecimal} would
 * add precision for arithmetic, but these bounds are used only for range checks (value ≥ min),
 * so floating-point rounding is not a concern here.
 *
 * <p>Any component the catalog omits is {@code null}; callers must null-check before using.
 */
public record FieldValidation(String pattern, Double min, Double max) {}
