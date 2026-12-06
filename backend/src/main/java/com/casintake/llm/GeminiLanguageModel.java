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
 * <p><b>Key handling.</b> The API key comes from the {@code LLM_API_KEY} environment
 * variable and is sent only in the {@code x-goog-api-key} request header — never in the
 * URL and never logged.  The constructor fails immediately if the key is absent so a
 * misconfigured application does not reach its first LLM call.
 *
 * <p><b>Request body.</b>
 * <ul>
 *   <li>{@code generationConfig.responseMimeType = "application/json"} requests structured output.</li>
 *   <li>{@code generationConfig.responseJsonSchema} carries the schema (not the old
 *       {@code responseSchema} field — the API reference marks that one as internal and
 *       recommends {@code responseJsonSchema} instead).</li>
 *   <li>{@code generationConfig.temperature = 0} for deterministic output.</li>
 *   <li>{@code generationConfig.maxOutputTokens} limits response length.</li>
 *   <li>{@code generationConfig.thinkingConfig.thinkingBudget} controls the number of
 *       thinking tokens; omitted when {@code thinkingBudget} is {@code null}.</li>
 * </ul>
 *
 * <p><b>Response parsing.</b> The text is assembled by joining the {@code text} field
 * from every part that does not have {@code "thought": true} (thinking parts are skipped).
 * The returned {@code ModelResponse.model()} is {@code "google/" + modelVersion} from the
 * response so the provider is always explicit.
 */
public class GeminiLanguageModel implements LanguageModel {

    private static final Logger log = LoggerFactory.getLogger(GeminiLanguageModel.class);

    private final String baseUrl;
    private final String model;
    private final int requestsPerMinute;
    private final String apiKey;
    private final HttpClient httpClient;
    private final ObjectMapper mapper;
    private final int maxOutputTokens;
    private final Integer thinkingBudget; // null = do not set thinkingConfig
    private final String  thinkingLevel;  // null = do not set; e.g. "MINIMAL", "LOW", "MEDIUM"
    private final AtomicBoolean first429Logged = new AtomicBoolean(false);

    // ── public constructors ───────────────────────────────────────────────────

    /**
     * @param maxOutputTokens  maximum tokens to generate per call
     * @param thinkingBudget   thinking-token budget, or {@code null} to omit {@code thinkingConfig}
     * @param thinkingLevel    thinking level (e.g. {@code "MINIMAL"}, {@code "LOW"}), or {@code null};
     *                         uses documented values from the Gemini API reference:
     *                         MINIMAL, LOW, MEDIUM, HIGH, XHIGH.
     *                         Only for Gemini 3+ models — an error is returned for older models.
     */
    public GeminiLanguageModel(
            String baseUrl, String model, int requestsPerMinute,
            String apiKey, ObjectMapper mapper,
            int maxOutputTokens, Integer thinkingBudget, String thinkingLevel) {
        this(baseUrl, model, requestsPerMinute, apiKey, mapper,
             maxOutputTokens, thinkingBudget, thinkingLevel, newProductionHttpClient());
    }

    /** Constructor for {@code maxOutputTokens} and {@code thinkingBudget} without thinking level. */
    public GeminiLanguageModel(
            String baseUrl, String model, int requestsPerMinute,
            String apiKey, ObjectMapper mapper,
            int maxOutputTokens, Integer thinkingBudget) {
        this(baseUrl, model, requestsPerMinute, apiKey, mapper,
             maxOutputTokens, thinkingBudget, null, newProductionHttpClient());
    }

    /** Backward-compatible 5-arg constructor used in existing tests and configurations. */
    public GeminiLanguageModel(
            String baseUrl, String model, int requestsPerMinute,
            String apiKey, ObjectMapper mapper) {
        this(baseUrl, model, requestsPerMinute, apiKey, mapper, 8192, null, null,
             newProductionHttpClient());
    }

    /**
     * Creates an {@link HttpClient} configured for production: 60-second connect timeout
     * so a stalled TCP handshake is detected promptly.  The per-request read timeout
     * (300 s) is set on each {@link HttpRequest} in {@link #buildHttpRequest}.
     */
    private static HttpClient newProductionHttpClient() {
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(60))
                .build();
    }

    // ── package-private constructor for tests (injectable HttpClient) ─────────

    GeminiLanguageModel(
            String baseUrl, String model, int requestsPerMinute,
            String apiKey, ObjectMapper mapper,
            int maxOutputTokens, Integer thinkingBudget, String thinkingLevel,
            HttpClient httpClient) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "LLM_API_KEY environment variable is not set or empty. "
                    + "Set it before starting the pipeline in live mode.");
        }
        this.baseUrl          = baseUrl;
        this.model            = model;
        this.requestsPerMinute = requestsPerMinute;
        this.apiKey           = apiKey;
        this.mapper           = mapper;
        this.maxOutputTokens  = maxOutputTokens;
        this.thinkingBudget   = thinkingBudget;
        this.thinkingLevel    = thinkingLevel;
        this.httpClient       = httpClient;
    }

    // ── LanguageModel ─────────────────────────────────────────────────────────

    @Override
    public ModelResponse complete(ModelRequest request) {
        HttpRequest httpRequest = buildHttpRequest(request);
        try {
            HttpResponse<String> response =
                    httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                if (response.statusCode() == 429 && first429Logged.compareAndSet(false, true)) {
                    // Log the full body of the first 429 so the quota error format is visible
                    log.warn("First 429 from Gemini (complete body): {}", response.body());
                }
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

    /**
     * Builds the HTTP request.  Package-private so tests can inspect the URI and headers
     * without making a network call.  The key appears in the {@code x-goog-api-key} header
     * and nowhere else.
     */
    HttpRequest buildHttpRequest(ModelRequest request) {
        String body = buildRequestBody(request);
        URI uri = URI.create(baseUrl + "/models/" + model + ":generateContent");
        return HttpRequest.newBuilder(uri)
                .header("Content-Type", "application/json")
                .header("x-goog-api-key", apiKey)   // key in header ONLY, never in URL
                .timeout(Duration.ofSeconds(300))    // D08 is ~12 k chars; allow 300 s
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    /** Package-private so tests can inspect the generated request JSON. */
    String buildRequestBody(ModelRequest request) {
        try {
            ObjectNode root = mapper.createObjectNode();

            // systemInstruction (optional)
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

            // generationConfig
            ObjectNode genConfig = mapper.createObjectNode()
                    .put("responseMimeType", "application/json")
                    .put("temperature", 0)
                    .put("maxOutputTokens", maxOutputTokens);

            if (request.responseSchema() != null) {
                // responseJsonSchema (not the old responseSchema) is the documented field
                // for providing a standard JSON Schema object in generationConfig.
                genConfig.set("responseJsonSchema", mapper.readTree(request.responseSchema()));
            }

            if (thinkingBudget != null || thinkingLevel != null) {
                // thinkingBudget and thinkingLevel are the documented field names from the
                // Gemini API reference (generationConfig.thinkingConfig.*).
                // Only send for models that support thinking; older models return an error.
                ObjectNode thinkingConfig = mapper.createObjectNode();
                if (thinkingBudget != null) thinkingConfig.put("thinkingBudget", thinkingBudget);
                if (thinkingLevel  != null) thinkingConfig.put("thinkingLevel",  thinkingLevel);
                genConfig.set("thinkingConfig", thinkingConfig);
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
     * Parses a Gemini generateContent response body.
     * <ul>
     *   <li>Throws if {@code candidates} is absent or empty.</li>
     *   <li>Throws if {@code finishReason} is present and is not {@code STOP}
     *       (includes the reason in the message).</li>
     *   <li>Joins the {@code text} field from every part where
     *       {@code "thought": true} is absent; throws if no text results.</li>
     *   <li>Returns {@code "google/" + modelVersion} as the model identifier.</li>
     *   <li>Populates prompt, candidate, thoughts and total token counts from
     *       {@code usageMetadata}.</li>
     * </ul>
     * Package-private so tests can call it directly with canned response bodies.
     */
    ModelResponse parseResponse(String body) {
        try {
            JsonNode root = mapper.readTree(body);

            // 1. candidates must be present and non-empty
            JsonNode candidates = root.path("candidates");
            if (!candidates.isArray() || candidates.isEmpty()) {
                throw new IllegalStateException(
                        "Gemini response has no candidates: " + abbrev(body));
            }
            JsonNode candidate = candidates.get(0);

            // 2. finishReason must be STOP (or absent, meaning generation is still in progress
            //    for streaming — but we use the non-streaming endpoint, so absent means normal)
            String finishReason = candidate.path("finishReason").asText(null);
            if (finishReason != null && !"STOP".equals(finishReason)) {
                throw new IllegalStateException(
                        "Gemini generation did not complete normally — finishReason="
                        + finishReason + ": " + abbrev(body));
            }

            // 3. parts must exist
            JsonNode parts = candidate.path("content").path("parts");
            if (!parts.isArray() || parts.isEmpty()) {
                throw new IllegalStateException(
                        "Gemini response has no parts in candidate: " + abbrev(body));
            }

            // 4. join text from all non-thought parts; skip thinking parts (thought: true)
            StringBuilder text = new StringBuilder();
            for (JsonNode part : parts) {
                if (part.path("thought").asBoolean(false)) continue;
                JsonNode textNode = part.path("text");
                if (textNode.isTextual() && !textNode.asText().isEmpty()) {
                    text.append(textNode.asText());
                }
            }
            if (text.length() == 0) {
                throw new IllegalStateException(
                        "Gemini response parts contain no text: " + abbrev(body));
            }

            // 5. model: "google/<modelVersion>" so the provider is always explicit
            String modelVersion = root.path("modelVersion").asText(model);
            String fullModel    = "google/" + modelVersion;

            // 6. token counts from usageMetadata
            JsonNode usage = root.path("usageMetadata");
            Integer promptTokens    = intOrNull(usage, "promptTokenCount");
            Integer candidateTokens = intOrNull(usage, "candidatesTokenCount");
            Integer thoughtsTokens  = intOrNull(usage, "thoughtsTokenCount");
            Integer totalTokens     = intOrNull(usage, "totalTokenCount");

            return new ModelResponse(text.toString(), fullModel,
                    promptTokens, candidateTokens, thoughtsTokens, totalTokens, 0);

        } catch (IOException e) {
            throw new UncheckedIOException("Failed to parse Gemini response body", e);
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static Integer intOrNull(JsonNode parent, String field) {
        return parent.has(field) ? parent.path(field).asInt() : null;
    }

    private static String abbrev(String s) {
        return s != null && s.length() > 300 ? s.substring(0, 300) + "…" : s;
    }
}
