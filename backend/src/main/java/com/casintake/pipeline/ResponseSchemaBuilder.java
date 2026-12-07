package com.casintake.pipeline;

import com.casintake.catalog.CatalogField;
import com.casintake.catalog.FieldCatalog;
import com.casintake.catalog.FieldOption;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * Generates the JSON response schema that is passed to the language model so it
 * structures its output correctly.
 * Everything — field ids, option codes, confidence levels, status values — comes from
 * the catalog or from {@link FieldStatus}; no string literal representing a status,
 * field id, or option code appears in this class's source.
 */
public class ResponseSchemaBuilder {

    private final FieldCatalog catalog;
    private final ObjectMapper mapper = new ObjectMapper();

    public ResponseSchemaBuilder(FieldCatalog catalog) {
        this.catalog = catalog;
    }

    /** Returns the schema as a JSON string ready for {@code ModelRequest.responseSchema()}. */
    public String build() {
        try {
            ObjectNode root = mapper.createObjectNode();
            root.put("type", "object");
            root.set("required", arrayOf("flags", "cases"));
            root.set("properties", rootProperties());
            return mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialise response schema", e);
        }
    }

    // ── root ─────────────────────────────────────────────────────────────────

    private ObjectNode rootProperties() {
        ObjectNode p = mapper.createObjectNode();
        p.set("flags",  arrayOfStrings());
        p.set("cases",  casesArraySchema());
        return p;
    }

    // ── cases ─────────────────────────────────────────────────────────────────

    private ObjectNode casesArraySchema() {
        ObjectNode s = mapper.createObjectNode();
        s.put("type", "array");
        s.set("items", caseItemSchema());
        return s;
    }

    private ObjectNode caseItemSchema() {
        ObjectNode s = mapper.createObjectNode();
        s.put("type", "object");
        s.set("required", arrayOf("case_index", "fields"));
        ObjectNode props = mapper.createObjectNode();
        props.set("case_index", mapper.createObjectNode().put("type", "integer"));
        props.set("label",      mapper.createObjectNode().put("type", "string"));
        props.set("fields",     fieldsObjectSchema());
        s.set("properties", props);
        return s;
    }

    // ── fields object ─────────────────────────────────────────────────────────

    private ObjectNode fieldsObjectSchema() {
        ObjectNode s = mapper.createObjectNode();
        s.put("type", "object");

        // require every catalog field id so the model always provides all fields
        ArrayNode required = mapper.createArrayNode();
        catalog.fields().forEach(f -> required.add(f.id()));
        s.set("required", required);

        ObjectNode props = mapper.createObjectNode();
        for (CatalogField field : catalog.fields()) {
            props.set(field.id(), fieldResultSchema(field));
        }
        s.set("properties", props);
        return s;
    }

    // ── field result ─────────────────────────────────────────────────────────

    private ObjectNode fieldResultSchema(CatalogField field) {
        ObjectNode s = mapper.createObjectNode();
        s.put("type", "object");
        s.set("required", arrayOf("status"));

        ObjectNode props = mapper.createObjectNode();
        props.set("status",     statusEnumSchema());
        props.set("value",      valueSchema(field));
        props.set("confidence", confidenceSchema());
        props.set("quotes",     arrayOfStrings());
        props.set("note",       mapper.createObjectNode().put("type", "string"));
        s.set("properties", props);
        return s;
    }

    private ObjectNode statusEnumSchema() {
        // drive the enum values from FieldStatus so there is one definition of the three statuses
        ArrayNode en = mapper.createArrayNode();
        for (FieldStatus fs : FieldStatus.values()) en.add(fs.wireValue());
        ObjectNode s = mapper.createObjectNode();
        s.put("type", "string");
        s.set("enum", en);
        return s;
    }

    private ObjectNode confidenceSchema() {
        String[] levels = catalog.confidenceLevels().toArray(new String[0]);
        return enumString(levels);
    }

    private ObjectNode valueSchema(CatalogField field) {
        return switch (field.type()) {
            case STRING, DATE   -> mapper.createObjectNode().put("type", "string");
            case INTEGER        -> mapper.createObjectNode().put("type", "integer");
            case NUMBER         -> mapper.createObjectNode().put("type", "number");
            case CODED          -> enumString(optionCodes(field));
            case CODED_MULTI    -> {
                ObjectNode items = enumString(optionCodes(field));
                ObjectNode arr   = mapper.createObjectNode().put("type", "array");
                arr.set("items", items);
                yield arr;
            }
            case STRING_LIST    -> arrayOfStrings();
        };
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private ObjectNode enumString(String[] values) {
        ArrayNode en = mapper.createArrayNode();
        for (String v : values) en.add(v);
        ObjectNode s = mapper.createObjectNode();
        s.put("type", "string");
        s.set("enum", en);
        return s;
    }

    private ObjectNode arrayOfStrings() {
        ObjectNode s = mapper.createObjectNode();
        s.put("type", "array");
        s.set("items", mapper.createObjectNode().put("type", "string"));
        return s;
    }

    private ArrayNode arrayOf(String... values) {
        ArrayNode a = mapper.createArrayNode();
        for (String v : values) a.add(v);
        return a;
    }

    private String[] optionCodes(CatalogField field) {
        return field.options().stream().map(FieldOption::code).toArray(String[]::new);
    }
}
