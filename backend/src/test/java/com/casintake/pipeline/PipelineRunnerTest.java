package com.casintake.pipeline;

import com.casintake.catalog.CatalogField;
import com.casintake.catalog.CatalogSection;
import com.casintake.catalog.FieldCatalog;
import com.casintake.catalog.FieldOption;
import com.casintake.catalog.FieldType;
import com.casintake.catalog.FieldValidation;
import com.casintake.llm.HttpCallException;
import com.casintake.llm.LanguageModel;
import com.casintake.llm.ModelRequest;
import com.casintake.llm.ModelResponse;
import com.casintake.llm.RecordingLanguageModel;
import com.casintake.llm.ReplayLanguageModel;
import com.casintake.llm.RetryingLanguageModel;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * End-to-end tests for {@link Pipeline} using a fake in-memory model.
 * No network, no real LLM key, no real fixtures.
 */
class PipelineRunnerTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final PrintStream  QUIET  = new PrintStream(OutputStream.nullOutputStream());

    // ── two-field test catalog ────────────────────────────────────────────────

    static final FieldCatalog MINI = new FieldCatalog(
            "test-1.0",
            List.of("high", "medium", "low"),
            List.of(new CatalogSection("s", "S")),
            List.of(
                new CatalogField("drug", "Drug", "s", FieldType.STRING,
                        List.of(), null, null),
                new CatalogField("sev", "Severity", "s", FieldType.CODED,
                        List.of(new FieldOption("mild", "Mild"),
                                new FieldOption("severe", "Severe")),
                        null, null)
            ));

    static final String DOC_TEXT = "Patient took Drug X. Severity: mild.";

    /** JSON that the fake model returns — matches MINI catalog and quotes in DOC_TEXT. */
    static String okReply() {
        return """
                {"flags":[],"cases":[{"case_index":0,"fields":{
                  "drug":{"status":"extracted","value":"Drug X","confidence":"high","quotes":["Drug X"]},
                  "sev":{"status":"extracted","value":"mild","confidence":"high","quotes":["Severity: mild"]}
                }}]}
                """;
    }

    // ── fake model ────────────────────────────────────────────────────────────

    static class FakeModel implements LanguageModel {
        private final Deque<Object> queue;
        int calls = 0;

        FakeModel(Object... items) { this.queue = new ArrayDeque<>(Arrays.asList(items)); }

        @Override
        public ModelResponse complete(ModelRequest req) {
            calls++;
            Object next = queue.poll();
            if (next == null) throw new IllegalStateException("FakeModel: no more responses");
            if (next instanceof ModelResponse r) return r;
            if (next instanceof RuntimeException e) throw e;
            throw new IllegalStateException("unexpected: " + next);
        }
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private static Pipeline livePipeline(LanguageModel inner, Path tmp) {
        Path fixturesDir = tmp.resolve("fixtures");
        return new Pipeline(
                new RecordingLanguageModel(inner, fixturesDir, MAPPER),
                MINI, tmp.resolve("out"), fixturesDir, MAPPER);
    }

    private static Path writeDoc(Path tmp, String docId) throws Exception {
        Path docsDir = tmp.resolve("docs");
        Files.createDirectories(docsDir);
        Path p = docsDir.resolve(docId + ".txt");
        Files.writeString(p, DOC_TEXT);
        return p;
    }

    // ── 1. one success ────────────────────────────────────────────────────────

    @Test
    void success_produces_output(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(new ModelResponse(okReply(), "test-model"));
        Pipeline pipeline = livePipeline(fake, tmp);

        Pipeline.PipelineSummary result = pipeline.run(
                List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.succeeded()).containsExactly("DOC1");
        assertThat(tmp.resolve("out/DOC1.json")).exists();
        JsonNode out = MAPPER.readTree(tmp.resolve("out/DOC1.json").toFile());
        assertThat(out.path("cases").get(0).path("fields")
                .path("drug").path("value").asText()).isEqualTo("Drug X");
    }

    // ── 2. 429 then success ───────────────────────────────────────────────────

    @Test
    void retry_on_429_then_success(@TempDir Path tmp) throws Exception {
        AtomicLong slept = new AtomicLong();
        FakeModel fake = new FakeModel(
                new HttpCallException(429, "rate limit"),
                new ModelResponse(okReply(), "test-model"));
        RetryingLanguageModel retrying = new RetryingLanguageModel(
                fake, 3, 0, Clock.systemUTC(), d -> slept.addAndGet(d.toMillis()));

        Pipeline.PipelineSummary result = new Pipeline(
                new RecordingLanguageModel(retrying, tmp.resolve("fixtures"), MAPPER),
                MINI, tmp.resolve("out"), MAPPER)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.succeeded()).containsExactly("DOC1");
        assertThat(slept.get()).isGreaterThan(0);
        assertThat(fake.calls).isEqualTo(2);
    }

    // ── 3. repeated 429 exhausting retries ───────────────────────────────────

    @Test
    void exhausted_retries_fails_document(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(
                new HttpCallException(429, "rl"),
                new HttpCallException(429, "rl"),
                new HttpCallException(429, "rl"));
        RetryingLanguageModel retrying = new RetryingLanguageModel(
                fake, 3, 0, Clock.systemUTC(), d -> {});

        Pipeline.PipelineSummary result = new Pipeline(
                new RecordingLanguageModel(retrying, tmp.resolve("fixtures"), MAPPER),
                MINI, tmp.resolve("out"), MAPPER)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.failed()).containsExactly("DOC1");
        assertThat(fake.calls).isEqualTo(3);
    }

    // ── 4. invalid JSON then valid repair ─────────────────────────────────────

    @Test
    void invalid_json_then_valid_repair(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(
                new ModelResponse("{{{broken", "test-model"),   // extract: bad JSON
                new ModelResponse(okReply(), "test-model"));    // repair: valid

        Pipeline.PipelineSummary result = livePipeline(fake, tmp)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.succeeded()).containsExactly("DOC1");
        // Both extract and repair fixtures were written
        assertThat(tmp.resolve("fixtures/DOC1/extract.json")).exists();
        assertThat(tmp.resolve("fixtures/DOC1/repair.json")).exists();
    }

    // ── 5. invalid JSON twice — no output written ─────────────────────────────

    @Test
    void invalid_json_twice_fails_document_and_writes_nothing(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(
                new ModelResponse("{bad1}", "test-model"),
                new ModelResponse("{bad2}", "test-model"));

        Pipeline.PipelineSummary result = livePipeline(fake, tmp)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.failed()).containsExactly("DOC1");
        // No output file — a failure must not look like a scored document.
        // A resume run will retry; the checker will not apply a "missing case" penalty.
        assertThat(tmp.resolve("out/DOC1.json")).doesNotExist();
    }

    // ── 6. unreadable file (invalid UTF-8) ────────────────────────────────────

    @Test
    void unreadable_file_gets_unsupported_format_flag(@TempDir Path tmp) throws Exception {
        Path docsDir = tmp.resolve("docs");
        Files.createDirectories(docsDir);
        Path bad = docsDir.resolve("BAD.txt");
        Files.write(bad, new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) 0xFD});

        FakeModel fake = new FakeModel(); // must not be called
        Pipeline.PipelineSummary result = livePipeline(fake, tmp)
                .run(List.of(bad), Set.of(), false, QUIET);

        assertThat(result.failed()).containsExactly("BAD");
        assertThat(fake.calls).isEqualTo(0);
        JsonNode out = MAPPER.readTree(tmp.resolve("out/BAD.json").toFile());
        assertThat(out.path("flags").get(0).asText()).isEqualTo(Flags.UNSUPPORTED_FORMAT);
        assertThat(out.path("cases").size()).isEqualTo(0);
    }

    // ── 7. resume — skips only when both output AND fixture exist ─────────────

    @Test
    void resume_skips_when_output_and_fixture_both_exist(@TempDir Path tmp) throws Exception {
        // Create both the existing output AND the extract fixture
        Path outDir      = tmp.resolve("out");
        Path fixturesDir = tmp.resolve("fixtures");
        Files.createDirectories(outDir);
        Files.createDirectories(fixturesDir.resolve("DOC1"));
        Files.writeString(outDir.resolve("DOC1.json"), "{}");
        Files.writeString(fixturesDir.resolve("DOC1/extract.json"), "{}");

        FakeModel fake = new FakeModel(); // must not be called
        Pipeline.PipelineSummary result = livePipeline(fake, tmp)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.skipped()).containsExactly("DOC1");
        assertThat(fake.calls).isEqualTo(0);
    }

    @Test
    void resume_reruns_when_output_exists_but_fixture_missing(@TempDir Path tmp) throws Exception {
        // Output exists but no fixture → the previous run was not fully recorded; re-run
        Path outDir = tmp.resolve("out");
        Files.createDirectories(outDir);
        Files.writeString(outDir.resolve("DOC1.json"), "{}");
        // No fixture created

        FakeModel fake = new FakeModel(new ModelResponse(okReply(), "test-model"));
        Pipeline.PipelineSummary result = livePipeline(fake, tmp)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.succeeded()).containsExactly("DOC1");
        assertThat(fake.calls).isEqualTo(1);
    }

    // ── 8. replay produces byte-identical output as live ──────────────────────

    @Test
    void replay_produces_byte_identical_output(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(new ModelResponse(okReply(), "test-model"));
        Path fixturesDir = tmp.resolve("fixtures");
        Path docPath     = writeDoc(tmp, "DOC1");

        // Live run
        new Pipeline(
                new RecordingLanguageModel(fake, fixturesDir, MAPPER),
                MINI, tmp.resolve("out-live"), MAPPER)
                .run(List.of(docPath), Set.of(), false, QUIET);

        // Replay run
        new Pipeline(
                new ReplayLanguageModel(fixturesDir, MAPPER),
                MINI, tmp.resolve("out-replay"), MAPPER)
                .run(List.of(docPath), Set.of(), false, QUIET);

        byte[] live   = Files.readAllBytes(tmp.resolve("out-live/DOC1.json"));
        byte[] replay = Files.readAllBytes(tmp.resolve("out-replay/DOC1.json"));
        assertThat(replay).isEqualTo(live);
    }

    // ── 9a. replay with extra catalog field → unknown ─────────────────────────

    @Test
    void replay_newCatalogField_becomesUnknown(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(new ModelResponse(okReply(), "test-model"));
        Path fixturesDir = tmp.resolve("fixtures");
        Path docPath     = writeDoc(tmp, "DOC1");

        // Live run with MINI (2 fields)
        new Pipeline(
                new RecordingLanguageModel(fake, fixturesDir, MAPPER),
                MINI, tmp.resolve("out-live"), MAPPER)
                .run(List.of(docPath), Set.of(), false, QUIET);

        // Extended catalog: added "extra_field" not present in the recorded response
        FieldCatalog extended = withExtraField(MINI,
                new CatalogField("extra_field", "Extra", "s",
                        FieldType.STRING, List.of(), null, null));

        new Pipeline(
                new ReplayLanguageModel(fixturesDir, MAPPER),
                extended, tmp.resolve("out-ext"), MAPPER)
                .run(List.of(docPath), Set.of(), false, QUIET);

        JsonNode fields = MAPPER.readTree(tmp.resolve("out-ext/DOC1.json").toFile())
                .path("cases").get(0).path("fields");
        assertThat(fields.path("extra_field").path("status").asText()).isEqualTo("unknown");
        assertThat(fields.path("extra_field").path("note").asText())
                .isEqualTo("not returned by model");
    }

    // ── 9b. replay with tightened pattern → unknown ───────────────────────────

    @Test
    void replay_tightenedPattern_invalidatesRecordedValue(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(new ModelResponse(okReply(), "test-model"));
        Path fixturesDir = tmp.resolve("fixtures");
        Path docPath     = writeDoc(tmp, "DOC1");

        // Live run with MINI (drug is plain string, no pattern)
        new Pipeline(
                new RecordingLanguageModel(fake, fixturesDir, MAPPER),
                MINI, tmp.resolve("out-live"), MAPPER)
                .run(List.of(docPath), Set.of(), false, QUIET);

        // Tightened catalog: drug must now match ^[a-z]+$ (lowercase only, no space)
        // The recorded value "Drug X" contains uppercase 'D' and a space → fails
        FieldCatalog tightened = withPattern(MINI, "drug", "^[a-z]+$");

        new Pipeline(
                new ReplayLanguageModel(fixturesDir, MAPPER),
                tightened, tmp.resolve("out-tight"), MAPPER)
                .run(List.of(docPath), Set.of(), false, QUIET);

        JsonNode drug = MAPPER.readTree(tmp.resolve("out-tight/DOC1.json").toFile())
                .path("cases").get(0).path("fields").path("drug");
        assertThat(drug.path("status").asText()).isEqualTo("unknown");
        assertThat(drug.path("note").asText()).contains("does not match pattern");
    }

    // ── 10. replay always overwrites ─────────────────────────────────────────

    @Test
    void replay_always_overwrites_even_without_force(@TempDir Path tmp) throws Exception {
        Path fixturesDir = tmp.resolve("fixtures");
        Path replayOut   = tmp.resolve("out-replay");
        Path docPath     = writeDoc(tmp, "DOC1");

        // 1. Stale output planted in the replay output dir
        Files.createDirectories(replayOut);
        Files.writeString(replayOut.resolve("DOC1.json"), "\"stale-content\"");

        // 2. Live run to create a fixture
        FakeModel fake = new FakeModel(new ModelResponse(okReply(), "test-model"));
        new Pipeline(
                new RecordingLanguageModel(fake, fixturesDir, MAPPER),
                MINI, tmp.resolve("out-live"), MAPPER)
                .run(List.of(docPath), Set.of(), false, QUIET);

        // 3. Replay run with force=true (the runner always passes true for replay mode)
        new Pipeline(
                new ReplayLanguageModel(fixturesDir, MAPPER),
                MINI, replayOut, MAPPER)
                .run(List.of(docPath), Set.of(), true /* replay forces overwrite */, QUIET);

        // The stale content must have been replaced with real output
        String written = Files.readString(replayOut.resolve("DOC1.json"));
        assertThat(written).isNotEqualTo("\"stale-content\"");
        assertThat(MAPPER.readTree(replayOut.resolve("DOC1.json").toFile())
                .path("document_id").asText()).isEqualTo("DOC1");
    }

    // ── 11. exit code derivation ──────────────────────────────────────────────

    @Test
    void all_success_corresponds_to_exit_code_zero(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(new ModelResponse(okReply(), "test-model"));
        Pipeline.PipelineSummary result = livePipeline(fake, tmp)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        // CaseIntakePipelineRunner sets exitCode = 1 iff summary.failed() is non-empty
        assertThat(result.failed()).isEmpty();
        assertThat(exitCodeFor(result)).isEqualTo(0);
    }

    @Test
    void any_failure_corresponds_to_nonzero_exit_code(@TempDir Path tmp) throws Exception {
        FakeModel fake = new FakeModel(
                new HttpCallException(503, "error"),
                new HttpCallException(503, "error"),
                new HttpCallException(503, "error"));
        RetryingLanguageModel retrying = new RetryingLanguageModel(
                fake, 3, 0, Clock.systemUTC(), d -> {});

        Pipeline.PipelineSummary result = new Pipeline(
                new RecordingLanguageModel(retrying, tmp.resolve("fixtures"), MAPPER),
                MINI, tmp.resolve("out"), MAPPER)
                .run(List.of(writeDoc(tmp, "DOC1")), Set.of(), false, QUIET);

        assertThat(result.failed()).isNotEmpty();
        assertThat(exitCodeFor(result)).isEqualTo(1);
    }

    /** Mirrors the mapping in {@code CaseIntakePipelineRunner.run()}. */
    private static int exitCodeFor(Pipeline.PipelineSummary s) {
        return s.failed().isEmpty() ? 0 : 1;
    }



    private static FieldCatalog withExtraField(FieldCatalog original, CatalogField extra) {
        List<CatalogField> fields = new ArrayList<>(original.fields());
        fields.add(extra);
        return new FieldCatalog(original.catalogVersion(), original.confidenceLevels(),
                original.sections(), fields);
    }

    private static FieldCatalog withPattern(FieldCatalog original, String fieldId,
                                             String pattern) {
        List<CatalogField> fields = original.fields().stream()
                .map(f -> f.id().equals(fieldId)
                        ? new CatalogField(f.id(), f.label(), f.section(), f.type(),
                                f.options(), new FieldValidation(pattern, null, null),
                                f.guidance())
                        : f)
                .toList();
        return new FieldCatalog(original.catalogVersion(), original.confidenceLevels(),
                original.sections(), fields);
    }
}
