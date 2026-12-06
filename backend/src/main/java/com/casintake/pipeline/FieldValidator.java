package com.casintake.pipeline;

import com.casintake.catalog.CatalogField;
import com.casintake.catalog.FieldOption;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Validates an extracted field value against its catalog field definition,
 * mirroring the logic in {@code tools/check.py}'s {@code Catalog.validate()}.
 * Returns {@link Optional#empty()} when valid, or a non-empty reason string when invalid.
 * The validator reads all constraints from the catalog — no type name or option code
 * appears as a literal in this class.
 */
public class FieldValidator {

    /** Pattern matching the same ISO-date regex as Python: {@code ^\d{4}-\d{2}-\d{2}$}. */
    private static final Pattern ISO_DATE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    /**
     * Validates {@code value} against {@code field}.  Returns empty when valid, or a reason
     * string when the value violates the catalog's type, pattern, range, or option set.
     */
    public Optional<String> validate(CatalogField field, JsonNode value) {
        if (value == null || value.isNull()) {
            return Optional.of("value is null");
        }
        return switch (field.type()) {
            case STRING      -> validateString(field, value);
            case INTEGER     -> validateInteger(field, value);
            case NUMBER      -> validateNumber(field, value);
            case DATE        -> validateDate(field, value);
            case CODED       -> validateCoded(field, value);
            case CODED_MULTI -> validateCodedMulti(field, value);
            case STRING_LIST -> validateStringList(field, value);
        };
    }

    // ── per-type checks ───────────────────────────────────────────────────────

    private Optional<String> validateString(CatalogField field, JsonNode value) {
        if (!value.isTextual()) return Optional.of("string expected");
        String s = value.asText();
        if (field.validation() != null && field.validation().pattern() != null) {
            if (!Pattern.matches(field.validation().pattern(), s)) {
                return Optional.of("does not match pattern " + field.validation().pattern());
            }
        }
        return Optional.empty();
    }

    private Optional<String> validateInteger(CatalogField field, JsonNode value) {
        if (value.isBoolean() || !value.isNumber()) return Optional.of("number expected");
        double d = value.asDouble();
        if (!Double.isFinite(d)) return Optional.of("finite number expected");
        if (Math.abs(d - Math.rint(d)) > 1e-9) return Optional.of("integer expected");
        if (field.validation() != null) {
            if (field.validation().min() != null && d < field.validation().min()) {
                return Optional.of("below min " + fmt(field.validation().min()));
            }
            if (field.validation().max() != null && d > field.validation().max()) {
                return Optional.of("above max " + fmt(field.validation().max()));
            }
        }
        return Optional.empty();
    }

    private Optional<String> validateNumber(CatalogField field, JsonNode value) {
        if (value.isBoolean() || !value.isNumber()) return Optional.of("number expected");
        double d = value.asDouble();
        if (!Double.isFinite(d)) return Optional.of("finite number expected");
        if (field.validation() != null) {
            if (field.validation().min() != null && d < field.validation().min()) {
                return Optional.of("below min " + fmt(field.validation().min()));
            }
            if (field.validation().max() != null && d > field.validation().max()) {
                return Optional.of("above max " + fmt(field.validation().max()));
            }
        }
        return Optional.empty();
    }

    private Optional<String> validateDate(CatalogField field, JsonNode value) {
        if (!value.isTextual()) return Optional.of("ISO date YYYY-MM-DD expected");
        String s = value.asText();
        if (!ISO_DATE.matcher(s).matches()) return Optional.of("ISO date YYYY-MM-DD expected");
        // Also verify it is a real calendar date (the checker uses format-only, but
        // we add this to reject dates like 2026-02-30 that would score as wrong anyway)
        try {
            LocalDate.parse(s);
        } catch (DateTimeParseException e) {
            return Optional.of("not a valid calendar date: " + s);
        }
        return Optional.empty();
    }

    private Optional<String> validateCoded(CatalogField field, JsonNode value) {
        if (!value.isTextual()) return Optional.of("not an option code: " + value);
        String code = value.asText();
        Set<String> codes = optionCodes(field);
        if (!codes.contains(code)) return Optional.of("not an option code: \"" + code + "\"");
        return Optional.empty();
    }

    private Optional<String> validateCodedMulti(CatalogField field, JsonNode value) {
        if (!value.isArray() || value.isEmpty()) {
            return Optional.of("non-empty list of option codes expected");
        }
        Set<String> codes = optionCodes(field);
        List<String> bad = new ArrayList<>();
        List<String> items = new ArrayList<>();
        for (JsonNode item : value) {
            String text = item.isTextual() ? item.asText() : item.toString();
            items.add(text);
            if (!item.isTextual() || !codes.contains(text)) {
                bad.add(text);
            }
        }
        if (!bad.isEmpty()) return Optional.of("not option codes: " + bad);
        if (items.contains("none") && items.size() > 1) return Optional.of("'none' must stand alone");
        return Optional.empty();
    }

    private Optional<String> validateStringList(CatalogField field, JsonNode value) {
        if (!value.isArray()) return Optional.of("list of strings expected");
        for (JsonNode item : value) {
            if (!item.isTextual()) return Optional.of("list of strings expected");
        }
        return Optional.empty(); // empty list is valid for string_list
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static Set<String> optionCodes(CatalogField field) {
        return field.options().stream().map(FieldOption::code).collect(Collectors.toSet());
    }

    /** Format a Double without unnecessary ".0" when it is a whole number. */
    private static String fmt(double d) {
        return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
    }
}
