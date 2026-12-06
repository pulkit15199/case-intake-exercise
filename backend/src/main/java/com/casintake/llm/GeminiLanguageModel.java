package com.casintake.llm;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Live {@link LanguageModel} implementation that calls the Gemini generateContent REST API
 * using {@link HttpClient} from the Java standard library.
 *
 * <p>The API key is read from the {@code LLM_API_KEY} environment variable and sent in
 * the {@code x-goog-api-key} request header.  It is never placed in the URL and never
 * logged.  The constructor fails immediately if the key is absent so a misconfigured
 * application does not reach its first LLM call before surfacing the error.
 *
 * <p>All requests include {@code generationConfig.responseMimeType = "application/json"}
 * so the model structures its output as JSON.  An optional {@code responseSchema} from
 * {@link ModelRequest} is forwarded verbatim into {@code generationConfig.responseSchema}.
 *
 * <p>No retries are implemented here; that is a separate step.  {@code requestsPerMinute}
 * is accepted and stored for the future throttle but not yet enforced.
 */
public class GeminiLanguageModel implements LanguageModel {

    private static final Logger log = LoggerFactory.getLogger(GeminiLanguageModel.class);

    private final String baseUrl;
    private final String model;
    private final int requestsPerMinute;   // stored for the throttle step
    private final String apiKey;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;
    /** Ensures we log the full 429 body exactly once per instance. */
    private final AtomicBoolean first429Logged = new AtomicBoolean(false);

    /**
     * @param baseUrl           e.g. {@code https://generativelanguage.googleapis.com/v1beta}
     *                          — no trailing slash
     * @param model             e.g. {@code gemini-flash-latest}
     * @param requestsPerMinute rate limit (not yet enforced)
     * @param apiKey            value of {@code LLM_API_KEY}; must be non-blank
     * @param mapper            Jackson ObjectMapper for building and parsing JSON
     */
    public GeminiLanguageModel(
            String baseUrl,
            String model,
            int requestsPerMinute,
            String apiKey,
            ObjectMapper mapper) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "LLM_API_KEY environment variable is not set or empty. "
                    + "Set it before starting the pipeline in live mode.");
        }
        this.baseUrl = baseUrl;
        this.model = model;
        this.requestsPerMinute = requestsPerMinute;
        this.apiKey = apiKey;
        this.httpClient = HttpClient.newHttpClient();
        this.mapper = mapper;
    }

    @Override
    public ModelResponse complete(ModelRequest request) {
        String body = buildRequestBody(request);
        URI uri = URI.create(baseUrl + "/models/" + model + ":generateContent");
        HttpRequest httpRequest = HttpRequest.newBuilder(uri)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> response =
                    httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                // Log the first 429 in full so we can inspect the real quota error format
                if (response.statusCode() == 429 && first429Logged.compareAndSet(false, true)) {
                    log.warn("First 429 from Gemini (full body for format inspection): {}",
                            response.body());
                }
                // Parse Retry-After from header; HttpCallException also checks the body
                Duration retryAfter = response.headers()
                        .firstValue("Retry-After")
                        .map(v -> { try { return Duration.ofSeconds(Long.parseLong(v)); }
                                    catch (NumberFormatException e2) { return null; } })
                        .orElse(null);
                throw new HttpCallException(response.statusCode(), response.body(), retryAfter);
            }
            return parseResponse(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(
                    "HTTP call to Gemini was interrupted for "
                    + request.documentId() + "/" + request.purpose(), e);
        } catch (IOException e) {
            throw new UncheckedIOException(
                    "HTTP call to Gemini failed for "
                    + request.documentId() + "/" + request.purpose(), e);
        }
    }

    // ── request building ──────────────────────────────────────────────────────

    private String buildRequestBody(ModelRequest request) {
        try {
            ObjectNode root = mapper.createObjectNode();

            // systemInstruction (optional) — top-level field, not inside contents
            if (request.systemInstruction() != null && !request.systemInstruction().isBlank()) {
                ObjectNode sysInstPart = mapper.createObjectNode()
                        .put("text", request.systemInstruction());
                ObjectNode sysInst = mapper.createObjectNode();
                sysInst.set("parts", mapper.createArrayNode().add(sysInstPart));
                root.set("systemInstruction", sysInst);
            }

            // contents — single user turn
            ObjectNode userPart = mapper.createObjectNode()
                    .put("text", request.userContent());
            ArrayNode userParts = mapper.createArrayNode().add(userPart);
            ObjectNode userTurn = mapper.createObjectNode().put("role", "user");
            userTurn.set("parts", userParts);
            root.set("contents", mapper.createArrayNode().add(userTurn));

            // generationConfig — always request JSON output
            ObjectNode genConfig = mapper.createObjectNode()
                    .put("responseMimeType", "application/json");
            if (request.responseSchema() != null) {
                // responseSchema is a JSON string; embed it as a JSON object in the config
                genConfig.set("responseSchema", mapper.readTree(request.responseSchema()));
            }
            root.set("generationConfig", genConfig);

            return mapper.writeValueAsString(root);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "Failed to build Gemini request body for "
                    + request.documentId() + "/" + request.purpose()
                    + " — check that responseSchema is valid JSON", e);
        }
    }

    // ── response parsing ──────────────────────────────────────────────────────

    /**
     * Parses a Gemini generateContent response body and extracts the generated text.
     *
     * <p>Package-private so the unit test can exercise it directly with a canned
     * response body without making a network call.
     *
     * <p>Expected shape (from the verified curl example):
     * <pre>
     *   candidates[0].content.parts[0].text   — the generated text
     *   modelVersion                           — the model that served the request
     * </pre>
     *
     * <p>Extra fields in {@code parts[0]} (e.g. {@code thoughtSignature} from thinking
     * models) are ignored.  {@code modelVersion} falls back to the configured model name
     * when absent from the response.
     */
    ModelResponse parseResponse(String body) {
        try {
            JsonNode root = mapper.readTree(body);

            JsonNode candidates = root.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw new IllegalStateException(
                        "Gemini response has no candidates array or it is empty: " + body);
            }

            JsonNode parts = candidates.get(0).path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                throw new IllegalStateException(
                        "Gemini response candidates[0].content.parts is missing or empty: " + body);
            }

            JsonNode text = parts.get(0).path("text");
            if (!text.isTextual()) {
                throw new IllegalStateException(
                        "Gemini response parts[0].text is not a string (got "
                        + text.getNodeType() + "): " + body);
            }

            // modelVersion is the actual model that served the request; fall back to the
            // configured name so ModelResponse.model() is always meaningful.
            String modelVersion = root.path("modelVersion").asText(model);

            // Extract token counts from usageMetadata when present
            JsonNode usage = root.path("usageMetadata");
            Integer promptTokens    = usage.has("promptTokenCount")
                    ? usage.path("promptTokenCount").asInt() : null;
            Integer candidateTokens = usage.has("candidatesTokenCount")
                    ? usage.path("candidatesTokenCount").asInt() : null;

            return new ModelResponse(text.asText(), modelVersion, promptTokens, candidateTokens);

        } catch (IOException e) {
            throw new UncheckedIOException("Failed to parse Gemini response body", e);
        }
    }
}
