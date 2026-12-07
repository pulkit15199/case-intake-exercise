package com.casintake.llm;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Unit tests for the recording/replay mechanism. No Spring context — a plain ObjectMapper
 * is sufficient because Jackson 2.14+ uses Class.getRecordComponents() to discover record
 * field names and does not need ParameterNamesModule for plain record deserialization.
 *
 * <p>Key-pattern rationale: the pipeline uses Google Cloud (Gemini) API keys.
 * These are always 39 characters: the literal prefix {@code AIza} followed by exactly
 * 35 characters from the base64url alphabet {@code [A-Za-z0-9_-]}.
 * The pattern {@code AIza[A-Za-z0-9_-]{35}} matches any such key with no false negatives
 * for the Google key format.  A second pattern covers generic {@code api_key} / {@code apiKey}
 * assignments to catch keys from other providers if the pipeline is extended.
 */
class LanguageModelTest {

    // A plain ObjectMapper is enough here: record component names come from
    // Class.getRecordComponents(), not from the -parameters bytecode attribute.
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final ModelRequest EXTRACT_REQUEST = new ModelRequest(
            "D01", Purpose.EXTRACT,
            "You are a pharmacovigilance expert.",
            "<document>Patient was given amoxicillin 500 mg.</document>",
            "{\"type\":\"object\"}");

    private static final ModelResponse STUB_RESPONSE =
            new ModelResponse("{\"cases\":[]}", "test/stub-model");

    // ── record-then-replay ────────────────────────────────────────────────────

    @Test
    void recording_returnsDelegateResponse(@TempDir Path fixtures) {
        ModelResponse result = new RecordingLanguageModel(req -> STUB_RESPONSE, fixtures, MAPPER)
                .complete(EXTRACT_REQUEST);
        assertThat(result).isEqualTo(STUB_RESPONSE);
    }

    @Test
    void recording_writesFixtureAtExpectedPath(@TempDir Path fixtures) {
        new RecordingLanguageModel(req -> STUB_RESPONSE, fixtures, MAPPER)
                .complete(EXTRACT_REQUEST);
        assertThat(fixtures.resolve("D01").resolve("extract.json")).exists();
    }

    @Test
    void replay_returnsRecordedResponse(@TempDir Path fixtures) {
        new RecordingLanguageModel(req -> STUB_RESPONSE, fixtures, MAPPER)
                .complete(EXTRACT_REQUEST);

        ModelResponse replayed = new ReplayLanguageModel(fixtures, MAPPER)
                .complete(EXTRACT_REQUEST);

        assertThat(replayed).isEqualTo(STUB_RESPONSE);
    }

    @Test
    void replay_extractAndRepairUseSeparateFixtures(@TempDir Path fixtures) {
        ModelRequest repairRequest = new ModelRequest(
                "D01", Purpose.REPAIR,
                "You are a pharmacovigilance expert.",
                "<document>text</document>\nPrevious response was not valid JSON.",
                null);
        ModelResponse repairResponse = new ModelResponse("{\"cases\":[]}", "test/stub-model");

        new RecordingLanguageModel(req -> repairResponse, fixtures, MAPPER).complete(repairRequest);

        assertThat(fixtures.resolve("D01").resolve("repair.json")).exists();
        assertThat(fixtures.resolve("D01").resolve("extract.json")).doesNotExist();
        assertThat(new ReplayLanguageModel(fixtures, MAPPER).complete(repairRequest))
                .isEqualTo(repairResponse);
    }

    // ── determinism: no timestamps or random values ───────────────────────────

    /**
     * Recording the same request twice must produce byte-for-byte identical fixture
     * files.  All fields in {@link Fixture} are plain strings or an enum — there are
     * no {@code Date}, {@code Instant}, UUID, or nonce fields that could vary between
     * writes.  This test makes that guarantee explicit and would catch a regression if
     * such a field were accidentally added.
     */
    @Test
    void recording_sameRequestProducesBytewiseIdenticalFixture(@TempDir Path fixtures) throws IOException {
        RecordingLanguageModel recorder =
                new RecordingLanguageModel(req -> STUB_RESPONSE, fixtures, MAPPER);
        Path dest = fixtures.resolve("D01").resolve("extract.json");

        recorder.complete(EXTRACT_REQUEST);
        byte[] first = Files.readAllBytes(dest);

        recorder.complete(EXTRACT_REQUEST);
        byte[] second = Files.readAllBytes(dest);

        assertThat(second).isEqualTo(first);
    }

    // ── missing-fixture error ──────────────────────────────────────────────────

    @Test
    void replay_missingFixture_throwsIllegalStateWithDocumentAndPurpose(@TempDir Path fixtures) {
        assertThatThrownBy(() ->
                new ReplayLanguageModel(fixtures, MAPPER).complete(EXTRACT_REQUEST))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("D01")
                .hasMessageContaining("EXTRACT");
    }

    // ── safe document id ──────────────────────────────────────────────────────

    @Test
    void modelRequest_rejectsForwardSlashInDocumentId() {
        assertThatThrownBy(() -> new ModelRequest(
                "D01/evil", Purpose.EXTRACT, "s", "u", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void modelRequest_rejectsBackslashInDocumentId() {
        assertThatThrownBy(() -> new ModelRequest(
                "D01\\evil", Purpose.EXTRACT, "s", "u", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void modelRequest_rejectsDotDotInDocumentId() {
        assertThatThrownBy(() -> new ModelRequest(
                "../evil", Purpose.EXTRACT, "s", "u", null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ── key-safety scan: temp fixtures ───────────────────────────────────────

    /**
     * Records all Purpose values and scans every written fixture for key-shaped strings.
     * The API key is passed as an HTTP header in GeminiLanguageModel and is never part of
     * ModelRequest, so it cannot appear in a fixture by construction — but this test makes
     * the guarantee explicit and catches future regressions.
     */
    @Test
    void writtenFixtures_containNoKeyShapedStrings(@TempDir Path fixtures) throws IOException {
        for (Purpose purpose : Purpose.values()) {
            ModelRequest req = new ModelRequest(
                    "D01", purpose,
                    "System instruction without any key.",
                    "User content without any key.",
                    purpose == Purpose.EXTRACT ? "{\"type\":\"object\"}" : null);
            new RecordingLanguageModel(r -> STUB_RESPONSE, fixtures, MAPPER).complete(req);
        }
        assertNoKeyShapedStrings(fixtures);
    }

    // ── key-safety scan: real fixtures directory ─────────────────────────────

    /**
     * Scans the committed {@code fixtures/} directory (sibling of {@code backend/}) for
     * key-shaped strings.  Skipped when the directory does not yet exist so the test
     * does not block a clean checkout.  Once fixtures are committed this test runs on
     * every build and would catch a key accidentally committed to the repo.
     */
    @Test
    void realFixturesDirectory_containsNoKeyShapedStrings() throws IOException {
        Path fixturesDir = Path.of("../fixtures");
        assumeTrue(Files.isDirectory(fixturesDir),
                "Skipping: ../fixtures does not exist yet");
        assertNoKeyShapedStrings(fixturesDir);
    }

    // ── shared scan helper ────────────────────────────────────────────────────

    private static void assertNoKeyShapedStrings(Path root) throws IOException {
        try (var stream = Files.walk(root)) {
            List<Path> jsonFiles = stream
                    .filter(p -> p.toString().endsWith(".json"))
                    .toList();
            assertThat(jsonFiles).isNotEmpty();

            for (Path file : jsonFiles) {
                String content = Files.readString(file);
                // Google Cloud API key (Gemini): "AIza" + exactly 35 base64url chars = 39 chars total
                assertThat(content)
                        .as("fixture %s must not contain a Gemini key-shaped string", file.getFileName())
                        .doesNotContainPattern("AIza[A-Za-z0-9_-]{35}");
                // Generic api_key / apiKey / api-key assignment from any provider
                assertThat(content)
                        .as("fixture %s must not contain an api_key assignment", file.getFileName())
                        .doesNotContainPattern("(?i)api[_-]?key\\s*[:=]\\s*\\S+");
            }
        }
    }
}
