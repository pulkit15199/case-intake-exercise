package com.casintake.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for {@link GeminiLanguageModel#parseResponse} and the constructor guard.
 * No network is used: a plain ObjectMapper and canned response bodies are sufficient.
 *
 * <p>The canned response body was captured from a live call to the Gemini
 * generateContent endpoint and stored here verbatim to pin the parsing logic.
 */
class GeminiLanguageModelTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    // A model instance used only for parsing: the fake non-blank key satisfies the
    // constructor guard; complete() is never called so no HTTP connection is made.
    private final GeminiLanguageModel gem = new GeminiLanguageModel(
            "https://unused.example", "gemini-flash-latest", 60, "fake-key", MAPPER);

    // The exact response body from the verified curl command.
    // candidates[0].content.parts[0].text = "ok"
    // modelVersion = "gemini-3.8-flash"
    // parts[0] also contains thoughtSignature (thinking model); our parser must ignore it.
    private static final String CANNED_RESPONSE = """
            {
              "candidates": [
                {
                  "content": {
                    "parts": [
                      {
                        "text": "ok",
                        "thoughtSignature": "EpgDCpUDAVjVB3uLJQtG1vnJELX91bDgIKgaSy9L1Q"
                      }
                    ],
                    "role": "model"
                  },
                  "finishReason": "STOP",
                  "index": 0
                }
              ],
              "usageMetadata": {
                "promptTokenCount": 5,
                "candidatesTokenCount": 1,
                "totalTokenCount": 67,
                "thoughtsTokenCount": 61
              },
              "modelVersion": "gemini-3.8-flash",
              "responseId": "yCEUa8LROZHZjNAP9M2wgQ8"
            }
            """;

    // ── happy path ────────────────────────────────────────────────────────────

    @Test
    void parseResponse_extractsTextFromCanonicalResponse() {
        ModelResponse response = gem.parseResponse(CANNED_RESPONSE);
        assertThat(response.text()).isEqualTo("ok");
    }

    @Test
    void parseResponse_extractsModelVersionFromCanonicalResponse() {
        ModelResponse response = gem.parseResponse(CANNED_RESPONSE);
        assertThat(response.model()).isEqualTo("gemini-3.8-flash");
    }

    @Test
    void parseResponse_ignoresThoughtSignatureAndOtherExtraFields() {
        // The thinking-model response has thoughtSignature alongside text in parts[0].
        // Parser must return only the text, not blow up on the extra field.
        ModelResponse response = gem.parseResponse(CANNED_RESPONSE);
        assertThat(response.text()).isEqualTo("ok");
    }

    @Test
    void parseResponse_fallsBackToConfiguredModelWhenVersionAbsent() {
        // Some response shapes omit modelVersion; fall back to the configured model name.
        String body = """
                {"candidates":[{"content":{"parts":[{"text":"hello"}]}}]}
                """;
        ModelResponse response = gem.parseResponse(body);
        assertThat(response.text()).isEqualTo("hello");
        assertThat(response.model()).isEqualTo("gemini-flash-latest");
    }

    // ── unexpected-shape errors ───────────────────────────────────────────────

    @Test
    void parseResponse_emptyCandidates_throwsWithCandidatesInMessage() {
        assertThatThrownBy(() -> gem.parseResponse("{\"candidates\":[]}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("candidates");
    }

    @Test
    void parseResponse_missingCandidates_throwsWithCandidatesInMessage() {
        assertThatThrownBy(() -> gem.parseResponse("{}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("candidates");
    }

    @Test
    void parseResponse_emptyParts_throwsWithPartsInMessage() {
        String body = "{\"candidates\":[{\"content\":{\"parts\":[]}}]}";
        assertThatThrownBy(() -> gem.parseResponse(body))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("parts");
    }

    @Test
    void parseResponse_textFieldIsObject_throwsWithTextInMessage() {
        // text must be a JSON string; a nested object is unexpected.
        String body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":{\"nested\":true}}]}}]}";
        assertThatThrownBy(() -> gem.parseResponse(body))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("text");
    }

    // ── constructor guard ─────────────────────────────────────────────────────

    @Test
    void constructor_rejectsNullApiKey() {
        assertThatThrownBy(() ->
                new GeminiLanguageModel("https://base", "model", 60, null, MAPPER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LLM_API_KEY");
    }

    @Test
    void constructor_rejectsBlankApiKey() {
        assertThatThrownBy(() ->
                new GeminiLanguageModel("https://base", "model", 60, "   ", MAPPER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LLM_API_KEY");
    }
}
