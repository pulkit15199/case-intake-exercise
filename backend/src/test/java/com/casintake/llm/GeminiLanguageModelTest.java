package com.casintake.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpResponse;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link GeminiLanguageModel}.  No real network: parsing is exercised with
 * canned response bodies loaded from {@code src/test/resources/gemini/sample-response.json},
 * and HTTP-level behaviour is exercised with a Mockito mock of {@link HttpClient}.
 */
class GeminiLanguageModelTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final ModelRequest REQ    =
            new ModelRequest("D01", Purpose.EXTRACT, "sys", "user", null);

    // Model used only for parse tests — never calls the network
    private final GeminiLanguageModel gem = new GeminiLanguageModel(
            "https://unused.example", "gemini-flash-latest", 0, "fake-key", MAPPER);

    // ── 1. sample-response.json (the real response format) ───────────────────

    @Test
    void parseResponse_extractsText_fromSampleFile() throws Exception {
        String body = loadSample();
        ModelResponse r = gem.parseResponse(body);
        assertThat(r.text()).isEqualTo("ok");
    }

    @Test
    void parseResponse_model_isPrefixedWithGoogle() throws Exception {
        ModelResponse r = gem.parseResponse(loadSample());
        // modelVersion from the response is "gemini-3.8-flash"; we prepend "google/"
        assertThat(r.model()).isEqualTo("google/gemini-3.8-flash");
    }

    @Test
    void parseResponse_tokenCounts_populatedFromSampleFile() throws Exception {
        ModelResponse r = gem.parseResponse(loadSample());
        assertThat(r.promptTokenCount()).isEqualTo(5);
        assertThat(r.candidateTokenCount()).isEqualTo(1);
        assertThat(r.thoughtsTokenCount()).isEqualTo(61);
        assertThat(r.totalTokenCount()).isEqualTo(67);
    }

    // ── 2. multiple parts — text is joined ───────────────────────────────────

    @Test
    void parseResponse_joinsTextFromMultipleParts() {
        String body = """
                {"candidates":[{"content":{"parts":[
                  {"text":"Hello"},
                  {"text":", world"}
                ]},"finishReason":"STOP"}],"modelVersion":"m"}
                """;
        assertThat(gem.parseResponse(body).text()).isEqualTo("Hello, world");
    }

    // ── 3. thought parts are skipped ─────────────────────────────────────────

    @Test
    void parseResponse_skipsPartsWithThoughtTrue() {
        String body = """
                {"candidates":[{"content":{"parts":[
                  {"text":"internal thinking…","thought":true},
                  {"text":"actual answer"}
                ]},"finishReason":"STOP"}],"modelVersion":"m"}
                """;
        assertThat(gem.parseResponse(body).text()).isEqualTo("actual answer");
    }

    // ── 4. fallback model name ────────────────────────────────────────────────

    @Test
    void parseResponse_fallsBackToConfiguredModel_whenVersionAbsent() {
        String body = """
                {"candidates":[{"content":{"parts":[{"text":"hi"}]},"finishReason":"STOP"}]}
                """;
        // No modelVersion in the response → prefix the configured model name
        assertThat(gem.parseResponse(body).model()).isEqualTo("google/gemini-flash-latest");
    }

    // ── 5. missing or empty candidates ───────────────────────────────────────

    @Test
    void parseResponse_emptyCandidates_throwsClearly() {
        assertThatThrownBy(() -> gem.parseResponse("{\"candidates\":[]}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("candidates");
    }

    @Test
    void parseResponse_missingCandidates_throwsClearly() {
        assertThatThrownBy(() -> gem.parseResponse("{}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("candidates");
    }

    // ── 6. non-STOP finish reason ─────────────────────────────────────────────

    @Test
    void parseResponse_maxTokensFinishReason_throwsWithReason() {
        String body = """
                {"candidates":[{"content":{"parts":[{"text":"partial"}]},
                 "finishReason":"MAX_TOKENS"}]}
                """;
        assertThatThrownBy(() -> gem.parseResponse(body))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("MAX_TOKENS");
    }

    @Test
    void parseResponse_safetyFinishReason_throwsWithReason() {
        String body = """
                {"candidates":[{"content":{"parts":[{"text":"…"}]},
                 "finishReason":"SAFETY"}]}
                """;
        assertThatThrownBy(() -> gem.parseResponse(body))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("SAFETY");
    }

    @Test
    void parseResponse_stopFinishReason_doesNotThrow() {
        // STOP is the only accepted finish reason
        String body = """
                {"candidates":[{"content":{"parts":[{"text":"ok"}]},
                 "finishReason":"STOP"}],"modelVersion":"m"}
                """;
        assertThat(gem.parseResponse(body).text()).isEqualTo("ok");
    }

    @Test
    void parseResponse_absentFinishReason_doesNotThrow() {
        // absent finishReason is also acceptable (streaming case, or model still running)
        String body = """
                {"candidates":[{"content":{"parts":[{"text":"ok"}]}}],"modelVersion":"m"}
                """;
        assertThat(gem.parseResponse(body).text()).isEqualTo("ok");
    }

    // ── 7. no-text cases ──────────────────────────────────────────────────────

    @Test
    void parseResponse_emptyParts_throwsClearly() {
        assertThatThrownBy(() -> gem.parseResponse(
                "{\"candidates\":[{\"content\":{\"parts\":[]},\"finishReason\":\"STOP\"}]}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("parts");
    }

    @Test
    void parseResponse_nonTextualTextField_throwsClearly() {
        // text is a JSON object, not a string → no text collected → error
        String body = "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":{\"k\":1}}]},"
                    + "\"finishReason\":\"STOP\"}]}";
        assertThatThrownBy(() -> gem.parseResponse(body))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("text");
    }

    // ── 8. 429 and 500 mapped to HttpCallException ────────────────────────────

    @Test
    @SuppressWarnings("unchecked")
    void complete_http429_throwsHttpCallException() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockResp = mock(HttpResponse.class);
        when(mockResp.statusCode()).thenReturn(429);
        when(mockResp.body()).thenReturn("{\"error\":{\"status\":\"RESOURCE_EXHAUSTED\"}}");
        when(mockResp.headers()).thenReturn(HttpHeaders.of(Map.of(), (k, v) -> true));
        // doReturn avoids the generic type mismatch that when(...).thenReturn() triggers
        // on HttpClient.send(request, handler) which is a generic method
        org.mockito.Mockito.doReturn(mockResp).when(mockClient).send(any(), any());

        GeminiLanguageModel g = new GeminiLanguageModel(
                "https://api", "model", 0, "key", MAPPER, 1024, null, null, mockClient);

        assertThatThrownBy(() -> g.complete(REQ))
                .isInstanceOf(HttpCallException.class)
                .satisfies(e -> assertThat(((HttpCallException) e).statusCode()).isEqualTo(429));
    }

    @Test
    @SuppressWarnings("unchecked")
    void complete_http500_throwsHttpCallException() throws Exception {
        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> mockResp = mock(HttpResponse.class);
        when(mockResp.statusCode()).thenReturn(500);
        when(mockResp.body()).thenReturn("Internal Server Error");
        when(mockResp.headers()).thenReturn(HttpHeaders.of(Map.of(), (k, v) -> true));
        org.mockito.Mockito.doReturn(mockResp).when(mockClient).send(any(), any());

        GeminiLanguageModel g = new GeminiLanguageModel(
                "https://api", "model", 0, "key", MAPPER, 1024, null, null, mockClient);

        assertThatThrownBy(() -> g.complete(REQ))
                .isInstanceOf(HttpCallException.class)
                .satisfies(e -> assertThat(((HttpCallException) e).statusCode()).isEqualTo(500));
    }

    // ── 9. key in header, never in URL ────────────────────────────────────────

    @Test
    void key_is_in_header_not_in_url() {
        GeminiLanguageModel g = new GeminiLanguageModel(
                "https://api.example.com/v1beta", "my-model",
                0, "super-secret-key", MAPPER, 1024, null);
        var req = g.buildHttpRequest(REQ);
        assertThat(req.uri().toString()).doesNotContain("super-secret-key");
        assertThat(req.headers().firstValue("x-goog-api-key")).hasValue("super-secret-key");
    }

    // ── 10. thinking level in request body ───────────────────────────────────

    @Test
    void thinkingLevel_appearsInRequestBody_whenSet() throws Exception {
        // MINIMAL is a documented thinkingLevel value from the Gemini API reference
        GeminiLanguageModel g = new GeminiLanguageModel(
                "https://api.example.com/v1beta", "my-model",
                0, "key", MAPPER, 1024, null, "MINIMAL");
        String body = g.buildRequestBody(REQ);
        var parsed = MAPPER.readTree(body);
        assertThat(parsed.path("generationConfig").path("thinkingConfig")
                .path("thinkingLevel").asText()).isEqualTo("MINIMAL");
    }

    @Test
    void thinkingLevel_absent_whenNotConfigured() throws Exception {
        // No thinkingLevel configured → thinkingConfig absent entirely
        GeminiLanguageModel g = new GeminiLanguageModel(
                "https://api.example.com/v1beta", "my-model", 0, "key", MAPPER);
        String body = g.buildRequestBody(REQ);
        var parsed = MAPPER.readTree(body);
        assertThat(parsed.path("generationConfig").has("thinkingConfig")).isFalse();
    }

    // ── 11. constructor guard ──────────────────────────────────────────────────

    @Test
    void constructor_rejectsNullApiKey() {
        assertThatThrownBy(() ->
                new GeminiLanguageModel("https://base", "model", 0, null, MAPPER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LLM_API_KEY");
    }

    @Test
    void constructor_rejectsBlankApiKey() {
        assertThatThrownBy(() ->
                new GeminiLanguageModel("https://base", "model", 0, "   ", MAPPER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("LLM_API_KEY");
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static String loadSample() throws Exception {
        var url = GeminiLanguageModelTest.class
                .getClassLoader().getResource("gemini/sample-response.json");
        assertThat(url).as("gemini/sample-response.json must be in test resources").isNotNull();
        return new String(url.openStream().readAllBytes());
    }
}
