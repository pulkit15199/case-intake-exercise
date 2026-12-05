package com.casintake.catalog;

/**
 * One entry in a coded or coded_multi field's option list, e.g. {code:"oral", label:"Oral"}.
 * Plain value record; Jackson deserialises it from the catalog JSON without any annotations
 * because the JSON keys match the record component names exactly.
 */
public record FieldOption(String code, String label) {}
