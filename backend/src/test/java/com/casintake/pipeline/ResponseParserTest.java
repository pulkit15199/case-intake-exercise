package com.casintake.pipeline;

import com.casintake.llm.ModelResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ResponseParserTest {

    private ResponseParser parser;

    @BeforeEach
    void setUp() {
        parser = new ResponseParser(new ObjectMapper());
    }

    private ModelResponse response(String text) {
        return new ModelResponse(text, "test/stub-model");
    }

    // ── valid input ────────────────────────────────────────────────────────────

    @Test
    void parse_emptyCasesArray_returnsEmptyResult() throws Exception {
        ExtractionResult result = parser.parse(response("""
                {"flags": ["no_adverse_event"], "cases": []}
                """));
        assertThat(result.cases()).isEmpty();
        assertThat(result.flags()).containsExactly("no_adverse_event");
    }

    @Test
    void parse_singleCase_returnsExtractedField() throws Exception {
        ExtractionResult result = parser.parse(response("""
                {
                  "flags": [],
                  "cases": [{
                    "case_index": 0,
                    "label": "Patient A",
                    "fields": {
                      "some_field": {
                        "status": "extracted",
                        "value": "abc",
                        "confidence": "high",
                        "quotes": ["exact text from doc"],
                        "note": null
                      }
                    }
                  }]
                }
                """));
        assertThat(result.cases()).hasSize(1);
        CaseResult c = result.cases().get(0);
        assertThat(c.caseIndex()).isEqualTo(0);
        assertThat(c.label()).isEqualTo("Patient A");
        FieldResult field = c.fields().get("some_field");
        assertThat(field.status()).isEqualTo(FieldStatus.EXTRACTED);
        assertThat(field.confidence()).isEqualTo("high");
        assertThat(field.quotes()).containsExactly("exact text from doc");
        assertThat(field.value().asText()).isEqualTo("abc");
    }

    @Test
    void parse_unknownStatus_valueIsNull() throws Exception {
        ExtractionResult result = parser.parse(response("""
                {"flags":[],"cases":[{"case_index":0,"fields":{
                  "f":{"status":"unknown"}
                }}]}
                """));
        FieldResult f = result.cases().get(0).fields().get("f");
        assertThat(f.status()).isEqualTo(FieldStatus.UNKNOWN);
        assertThat(f.value()).isNull();
    }

    @Test
    void parse_missingFlagsKey_returnEmptyFlags() throws Exception {
        ExtractionResult result = parser.parse(response("""
                {"cases": []}
                """));
        assertThat(result.flags()).isEmpty();
    }

    // ── code-fence stripping ──────────────────────────────────────────────────

    @Test
    void stripCodeFences_stripsJsonFence() {
        String input  = "```json\n{\"cases\":[]}\n```";
        String result = ResponseParser.stripCodeFences(input);
        assertThat(result).isEqualTo("{\"cases\":[]}");
    }

    @Test
    void stripCodeFences_stripsPlainFence() {
        String input  = "```\n{\"cases\":[]}\n```";
        String result = ResponseParser.stripCodeFences(input);
        assertThat(result).isEqualTo("{\"cases\":[]}");
    }

    @Test
    void stripCodeFences_leavesPlainJsonAlone() {
        String input  = "{\"cases\":[]}";
        assertThat(ResponseParser.stripCodeFences(input)).isEqualTo(input);
    }

    @Test
    void parse_codeWrappedResponse_parsesCorrectly() throws Exception {
        ExtractionResult result = parser.parse(response("""
                ```json
                {"flags": [], "cases": []}
                ```
                """));
        assertThat(result.cases()).isEmpty();
    }

    // ── error cases ────────────────────────────────────────────────────────────

    @Test
    void parse_invalidJson_throwsModelResponseException() {
        assertThatThrownBy(() -> parser.parse(response("not json {")))
                .isInstanceOf(ModelResponseException.class)
                .hasMessageContaining("not valid JSON");
    }

    @Test
    void parse_missingCasesArray_throwsModelResponseException() {
        assertThatThrownBy(() -> parser.parse(response("{\"flags\":[]}")))
                .isInstanceOf(ModelResponseException.class)
                .hasMessageContaining("cases");
    }

    @Test
    void parse_casesIsNotArray_throwsModelResponseException() {
        assertThatThrownBy(() -> parser.parse(response("{\"cases\": \"wrong\"}")))
                .isInstanceOf(ModelResponseException.class)
                .hasMessageContaining("cases");
    }

    @Test
    void parse_unknownFieldStatus_throwsWithFieldIdAndStatus() {
        String json = """
                {"flags":[],"cases":[{"case_index":0,"fields":{
                  "my_field":{"status":"BOGUS_STATUS"}
                }}]}
                """;
        assertThatThrownBy(() -> parser.parse(response(json)))
                .isInstanceOf(ModelResponseException.class)
                .hasMessageContaining("my_field")
                .hasMessageContaining("BOGUS_STATUS");
    }

    @Test
    void parse_nullStatusKey_throwsWithFieldId() {
        String json = """
                {"flags":[],"cases":[{"case_index":0,"fields":{
                  "other_field":{}
                }}]}
                """;
        assertThatThrownBy(() -> parser.parse(response(json)))
                .isInstanceOf(ModelResponseException.class)
                .hasMessageContaining("other_field");
    }
}
