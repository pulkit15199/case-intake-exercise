package com.casintake.pipeline;

import com.casintake.llm.ModelResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Parses the model's raw response text into an {@link ExtractionResult}.
 * Does not validate field values against the catalog — that is the Validator's job.
 * Throws {@link ModelResponseException} on any structural problem so the caller can
 * decide whether to attempt a repair call.
 */
public class ResponseParser {

    private final ObjectMapper mapper;

    public ResponseParser(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Parses {@code response.text()} into an {@link ExtractionResult}.
     *
     * @throws ModelResponseException if the text is not valid JSON, lacks a {@code cases}
     *         array, or contains a field with an unrecognised {@code status} value
     */
    public ExtractionResult parse(ModelResponse response) throws ModelResponseException {
        String text   = stripCodeFences(response.text());
        JsonNode root = parseJson(text);

        if (!root.has("cases") || !root.path("cases").isArray()) {
            throw new ModelResponseException(
                    "Response is missing the 'cases' array: " + abbreviated(text));
        }

        List<String> flags    = parseFlags(root);
        List<CaseResult> cases = parseCases(root.path("cases"));
        return new ExtractionResult(flags, cases);
    }

    // ── parsing helpers ───────────────────────────────────────────────────────

    private JsonNode parseJson(String text) throws ModelResponseException {
        try {
            return mapper.readTree(text);
        } catch (JsonProcessingException e) {
            throw new ModelResponseException(
                    "Response is not valid JSON: " + e.getMessage()
                    + " — text was: " + abbreviated(text),
                    e);
        }
    }

    private List<String> parseFlags(JsonNode root) {
        List<String> flags = new ArrayList<>();
        JsonNode flagsNode = root.path("flags");
        if (flagsNode.isArray()) {
            for (JsonNode f : flagsNode) {
                flags.add(f.asText());
            }
        }
        return flags;
    }

    private List<CaseResult> parseCases(JsonNode casesNode) throws ModelResponseException {
        List<CaseResult> cases = new ArrayList<>();
        for (JsonNode caseNode : casesNode) {
            int    caseIndex = caseNode.path("case_index").asInt(0);
            String label     = caseNode.path("label").isMissingNode()
                               ? null : caseNode.path("label").asText(null);
            Map<String, FieldResult> fields = parseFields(caseNode.path("fields"), caseIndex);
            cases.add(new CaseResult(caseIndex, label, fields));
        }
        return cases;
    }

    private Map<String, FieldResult> parseFields(JsonNode fieldsNode, int caseIndex)
            throws ModelResponseException {
        Map<String, FieldResult> fields = new LinkedHashMap<>();
        if (!fieldsNode.isObject()) return fields;
        for (Map.Entry<String, JsonNode> entry : fieldsNode.properties()) {
            fields.put(entry.getKey(),
                       parseFieldResult(entry.getKey(), entry.getValue(), caseIndex));
        }
        return fields;
    }

    private FieldResult parseFieldResult(String fieldId, JsonNode node, int caseIndex)
            throws ModelResponseException {
        // keep the raw string so the error message is precise even when status is null
        String     rawStatus = node.path("status").asText(null);
        FieldStatus status   = FieldStatus.fromWireValue(rawStatus);
        if (status == null) {
            throw new ModelResponseException(
                    "Case " + caseIndex + ", field '" + fieldId + "' has unrecognised status: "
                    + (rawStatus == null ? "null (key absent)" : "\"" + rawStatus + "\""));
        }

        JsonNode rawValue = node.path("value");
        JsonNode value    = rawValue.isMissingNode() || rawValue.isNull() ? null : rawValue;

        String confidence = node.path("confidence").isMissingNode()
                            ? null : node.path("confidence").asText(null);

        List<String> quotes = new ArrayList<>();
        JsonNode quotesNode = node.path("quotes");
        if (quotesNode.isArray()) {
            for (JsonNode q : quotesNode) quotes.add(q.asText());
        }

        String note = node.path("note").isMissingNode() ? null : node.path("note").asText(null);

        return new FieldResult(status, value, confidence, quotes, note);
    }

    // ── code-fence stripping ──────────────────────────────────────────────────

    /**
     * Strips a Markdown code fence wrapper (e.g. {@code ```json ... ```}) if present.
     * Package-private so it can be tested in isolation.
     * The stripping is explicit — the caller can see it happened — rather than silent,
     * so if the model stops wrapping its output the tests will tell you.
     */
    static String stripCodeFences(String text) {
        String s = text.strip();
        if (!s.startsWith("```")) return s;
        int nl = s.indexOf('\n');
        if (nl < 0) return s;   // malformed fence with no newline
        String inner         = s.substring(nl + 1);
        String innerStripped = inner.stripTrailing();
        if (innerStripped.endsWith("```")) {
            return innerStripped.substring(0, innerStripped.length() - 3).stripTrailing();
        }
        return inner;
    }

    private static String abbreviated(String text) {
        return text.length() > 200 ? text.substring(0, 200) + "…" : text;
    }
}
