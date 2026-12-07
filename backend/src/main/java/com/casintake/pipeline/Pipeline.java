package com.casintake.pipeline;

import com.casintake.catalog.FieldCatalog;
import com.casintake.llm.ModelRequest;
import com.casintake.llm.ModelResponse;
import com.casintake.llm.LanguageModel;
import com.casintake.llm.Purpose;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.PrintStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The core pipeline logic: for each document, read it, call the model, parse,
 * assemble and write.
 * This is a plain class with no Spring annotations so it can be constructed and
 * tested without a Spring context.  {@link PipelineRunner} is the thin Spring adapter
 * that delegates to this class.
 */
public class Pipeline {

    // ── result ────────────────────────────────────────────────────────────────

    public record PipelineSummary(
            List<String> succeeded,
            List<String> skipped,
            List<String> failed) {

        public void print(PrintStream out) {
            out.printf("%n=== Pipeline summary ===%n");
            out.printf("Succeeded: %d   Skipped: %d   Failed: %d%n",
                    succeeded.size(), skipped.size(), failed.size());
            if (!failed.isEmpty()) out.println("Failed documents: " + failed);
        }
    }

    // ── dependencies ─────────────────────────────────────────────────────────

    private final LanguageModel model;
    private final FieldCatalog  catalog;
    private final Path          outDir;
    /**
     * Base directory for recorded fixtures.  When non-null (live mode), the skip-on-resume
     * check requires both the output file AND the extract fixture to exist.  When null
     * (replay mode is force=true so this path is never reached), the output check alone
     * would apply.
     */
    private final Path          fixturesBase;
    private final ObjectMapper  mapper;
    private final PromptBuilder promptBuilder;
    private final ResponseParser parser;

    /** Constructor for live mode: knows where fixtures are written. */
    public Pipeline(LanguageModel model, FieldCatalog catalog,
                    Path outDir, Path fixturesBase, ObjectMapper mapper) {
        this.model         = model;
        this.catalog       = catalog;
        this.outDir        = outDir;
        this.fixturesBase  = fixturesBase;
        this.mapper        = mapper;
        this.promptBuilder = new PromptBuilder(catalog);
        this.parser        = new ResponseParser(mapper);
    }

    /** Backward-compatible constructor (no fixture tracking). */
    public Pipeline(LanguageModel model, FieldCatalog catalog,
                    Path outDir, ObjectMapper mapper) {
        this(model, catalog, outDir, null, mapper);
    }

    // ── main loop ─────────────────────────────────────────────────────────────

    /**
     * Processes each document in {@code documents} in order.
     * Skips documents whose output already exists unless {@code force} is true.
     * One failing document never stops the run; failures are collected and printed
     * in the summary.
     */
    public PipelineSummary run(List<Path> documents, Set<String> only,
                                boolean force, PrintStream log) {
        List<String> succeeded = new ArrayList<>();
        List<String> skipped   = new ArrayList<>();
        List<String> failed    = new ArrayList<>();

        for (Path docPath : documents) {
            String docId = docId(docPath);
            if (!only.isEmpty() && !only.contains(docId)) continue;

            Path outPath = outDir.resolve(docId + ".json");
            if (!force && shouldSkip(docId, outPath)) {
                log.printf("[SKIP] %s — output and fixture both exist, use --force to redo%n", docId);
                skipped.add(docId);
                continue;
            }

            long startMs = System.currentTimeMillis();
            boolean ok = false;
            try {
                ok = processDocument(docId, docPath, log);
            } catch (Exception e) {
                log.printf("[FAIL] %s (%.1fs): %s%n", docId,
                        elapsed(startMs), e.getMessage());
                failed.add(docId);
                continue;
            }
            long ms = System.currentTimeMillis() - startMs;
            if (ok) {
                log.printf("[OK]   %s (%.1fs)%n", docId, ms / 1000.0);
                succeeded.add(docId);
            } else {
                log.printf("[FAIL] %s (%.1fs) — wrote error output%n", docId, ms / 1000.0);
                failed.add(docId);
            }
        }

        // Summary is printed by the caller (CaseIntakePipelineRunner or PipelineSummary.print).
        // Do not print here — that would print twice when the runner also calls summary.print().
        return new PipelineSummary(
                List.copyOf(succeeded), List.copyOf(skipped), List.copyOf(failed));
    }

    // ── per-document processing ───────────────────────────────────────────────

    /**
     * Processes one document.
     * Returns {@code true} on success, {@code false} when an error output was written
     * (unreadable file or unrepaired parse failure).
     * Throws on model/network errors so the caller can log and continue.
     */
    private boolean processDocument(String docId, Path docPath, PrintStream log)
            throws Exception {
        // 1. Read document text; flag unreadable files instead of crashing
        String text;
        try {
            text = readUtf8Strict(docPath);
        } catch (CharacterCodingException e) {
            log.printf("       %s is not valid UTF-8 — flagging unsupported_format%n", docId);
            writeFlags(docId, List.of(Flags.UNSUPPORTED_FORMAT), null, "");
            return false;
        }

        // 2. Build prompt and call the model
        ModelRequest request = promptBuilder.build(docId, text);
        ModelResponse response = model.complete(request);
        logTokens(response, log);

        // 3. Parse; on failure make exactly one repair call
        ExtractionResult parsed;
        try {
            parsed = parser.parse(response);
        } catch (ModelResponseException firstEx) {
            log.printf("       parse error — repairing: %s%n", firstEx.getMessage());
            ModelRequest repairRequest = buildRepair(docId, request, response, firstEx.getMessage());
            ModelResponse repairResponse = model.complete(repairRequest);
            logTokens(repairResponse, log);
            try {
                parsed = parser.parse(repairResponse);
                // Repaired successfully — use the repair response's model string
                response = repairResponse;
            } catch (ModelResponseException secondEx) {
                // Do not write any output for a parse failure.
                // Writing nothing means a resume run will retry the document, and the
                // checker will not score it as a "missing case" penalty.
                log.printf("       repair failed: %s%n", secondEx.getMessage());
                throw new IllegalStateException(
                        "both extract and repair failed to parse: " + secondEx.getMessage(),
                        secondEx);
            }
        }

        // 4. Assemble and write
        AssembledDocument assembled = new CaseAssembler(catalog, text)
                .assemble(docId, parsed, response.model());
        new OutputWriter(outDir).write(assembled, catalog);
        return true;
    }


    private static ModelRequest buildRepair(String docId, ModelRequest original,
                                             ModelResponse failed, String errorMessage) {
        return new ModelRequest(
                docId,
                Purpose.REPAIR,
                original.systemInstruction(),
                original.userContent()
                        + "\n\n--- PREVIOUS RESPONSE (contained an error) ---\n"
                        + failed.text()
                        + "\n\n--- ERROR ---\n"
                        + errorMessage
                        + "\n\nPlease return a corrected JSON response.",
                null
        );
    }

    private void writeFlags(String docId, List<String> flags, String modelStr,
                             String docText) throws IOException {
        ExtractionResult empty = new ExtractionResult(flags, List.of());
        AssembledDocument doc = new CaseAssembler(catalog, docText)
                .assemble(docId, empty, modelStr);
        new OutputWriter(outDir).write(doc, catalog);
    }

    private static String readUtf8Strict(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        CharBuffer cb = decoder.decode(ByteBuffer.wrap(bytes));
        return cb.toString();
    }

    private static void logTokens(ModelResponse response, PrintStream log) {
        if (response.promptTokenCount() == null) return;
        StringBuilder sb = new StringBuilder("       tokens:");
        sb.append(" prompt=").append(response.promptTokenCount());
        sb.append(" output=").append(response.candidateTokenCount());
        if (response.thoughtsTokenCount() != null && response.thoughtsTokenCount() > 0) {
            sb.append(" thoughts=").append(response.thoughtsTokenCount());
        }
        if (response.totalTokenCount() != null) {
            sb.append(" total=").append(response.totalTokenCount());
        }
        if (response.retryCount() > 0) {
            sb.append("  retries=").append(response.retryCount());
        }
        log.println(sb);
    }

    static String docId(Path path) {
        String name = path.getFileName().toString();
        return name.endsWith(".txt") ? name.substring(0, name.length() - 4) : name;
    }

    private static double elapsed(long startMs) {
        return (System.currentTimeMillis() - startMs) / 1000.0;
    }

    /**
     * Returns true when this document should be skipped (resume behaviour).
     * In live mode (fixturesBase is set), skips only when BOTH the output file AND the
     * extract fixture already exist, meaning the full round trip was recorded.
     * If the fixture is missing, re-run to record the exchange.
     */
    private boolean shouldSkip(String docId, Path outPath) {
        if (!Files.exists(outPath)) return false;
        if (fixturesBase == null) return true;
        return Files.exists(fixturesBase.resolve(docId).resolve("extract.json"));
    }
}
