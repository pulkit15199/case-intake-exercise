package com.casintake.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * MockMvc tests for the REST API layer.
 *
 * <p>All files are written to a static temp directory created in a static
 * initializer.  We cannot use {@code @TempDir static} with
 * {@code @DynamicPropertySource}: Spring loads the application context (and
 * therefore calls {@code @DynamicPropertySource}) before JUnit 5's
 * {@code TempDirectory} extension runs its {@code @BeforeAll} callback, so the
 * {@code @TempDir} field would still be {@code null} when Spring needs the paths.
 * The static initialiser runs before either framework, which is why it is safe.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.MOCK)
@AutoConfigureMockMvc
class ApiControllerTest {

    @Autowired MockMvc       mvc;
    @Autowired ObjectMapper  mapper;

    // ── temp directory (guaranteed to exist before @DynamicPropertySource) ──

    private static final Path ROOT = createRoot();

    private static Path createRoot() {
        try {
            Path dir     = Files.createTempDirectory("api-controller-test-");
            Path docsDir = dir.resolve("docs");
            Path outDir  = dir.resolve("out");
            Files.createDirectories(docsDir);
            Files.createDirectories(outDir);
            writeCatalog(dir.resolve("catalog.json"));
            writeDoc(docsDir, "D01", "Re: Suspected adverse reaction\n\nPatient took drug X. Reaction: rash.");
            writeDoc(docsDir, "D02", "St Somewhere Hospital\n\nSubject: Product quality complaint");
            writeOutput(outDir, "D01");
            // D02 intentionally has no output file
            return dir;
        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("catalog.path",         () -> ROOT.resolve("catalog.json").toString());
        r.add("api.documents-path",   () -> ROOT.resolve("docs").toString());
        r.add("api.out-path",         () -> ROOT.resolve("out").toString());
    }

    @AfterAll
    static void cleanup() throws IOException {
        Files.walk(ROOT).sorted(Comparator.reverseOrder())
                .forEach(p -> { try { Files.delete(p); } catch (IOException ignored) {} });
    }

    // ── catalog ───────────────────────────────────────────────────────────────

    @Test
    void getCatalog_returnsCatalogVersionAndFields() throws Exception {
        mvc.perform(get("/api/catalog").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.catalogVersion").value("test-1.0"))
                .andExpect(jsonPath("$.confidenceLevels[0]").value("high"))
                .andExpect(jsonPath("$.fields[0].id").value("drug"))
                .andExpect(jsonPath("$.fields[0].type").value("string"))
                .andExpect(jsonPath("$.fields[1].type").value("coded"))
                .andExpect(jsonPath("$.fields[1].options[0].code").value("mild"))
                .andExpect(jsonPath("$.sections[0].id").value("s"))
                .andExpect(jsonPath("$.offsetNote").isNotEmpty());
    }

    // ── document list ─────────────────────────────────────────────────────────

    @Test
    void listDocuments_returnsTwoDocumentsSortedById() throws Exception {
        mvc.perform(get("/api/documents").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value("D01"))
                .andExpect(jsonPath("$[1].id").value("D02"));
    }

    @Test
    void listDocuments_D01_hasCasesAndReTitle() throws Exception {
        mvc.perform(get("/api/documents").accept(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[0].title").value("Suspected adverse reaction"))
                .andExpect(jsonPath("$[0].caseCount").value(0))   // output file has cases: []
                .andExpect(jsonPath("$[0].flags[0]").value("no_adverse_event"));
    }

    @Test
    void listDocuments_D02_hasNoOutputFlag() throws Exception {
        mvc.perform(get("/api/documents").accept(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$[1].id").value("D02"))
                .andExpect(jsonPath("$[1].title").value("Product quality complaint"))
                .andExpect(jsonPath("$[1].caseCount").value(0))
                .andExpect(jsonPath("$[1].flags[0]").value("no_output_file"));
    }

    // ── document detail ───────────────────────────────────────────────────────

    @Test
    void getDocument_D01_returnsTextAndExtraction() throws Exception {
        mvc.perform(get("/api/documents/D01").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("D01"))
                .andExpect(jsonPath("$.text").value(org.hamcrest.Matchers.containsString("drug X")))
                .andExpect(jsonPath("$.offsetNote").isNotEmpty())
                .andExpect(jsonPath("$.extraction.document_id").value("D01"))
                .andExpect(jsonPath("$.extraction.cases").isArray());
    }

    @Test
    void getDocument_noCases_extractionHasEmptyCasesArray() throws Exception {
        // D01's output has no cases (flags only), confirming the shape is valid
        mvc.perform(get("/api/documents/D01").accept(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.extraction.cases.length()").value(0));
    }

    // ── 404 ───────────────────────────────────────────────────────────────────

    @Test
    void getDocument_unknownId_returns404WithJsonError() throws Exception {
        mvc.perform(get("/api/documents/ZZZNOTEXIST").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"))
                .andExpect(jsonPath("$.message").isNotEmpty());
    }

    // ── invalid id ────────────────────────────────────────────────────────────

    @Test
    void getDocument_idWithDots_returns400() throws Exception {
        mvc.perform(get("/api/documents/..fake").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void getDocument_idWithSpecialChars_returns400() throws Exception {
        mvc.perform(get("/api/documents/D01!bad").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    // ── CORS ──────────────────────────────────────────────────────────────────

    @Test
    void getCatalog_hasCorsHeader() throws Exception {
        mvc.perform(get("/api/catalog")
                        .header("Origin", "http://localhost:5173")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "http://localhost:5173"));
    }

    // ── test-data helpers ─────────────────────────────────────────────────────

    private static void writeCatalog(Path path) throws IOException {
        String json = """
                {
                  "catalog_version": "test-1.0",
                  "confidence_levels": ["high","medium","low"],
                  "sections": [{"id":"s","label":"S"}],
                  "fields": [
                    {"id":"drug","label":"Drug","section":"s","type":"string"},
                    {"id":"sev","label":"Severity","section":"s","type":"coded",
                     "options":[{"code":"mild","label":"Mild"},{"code":"severe","label":"Severe"}]}
                  ]
                }
                """;
        Files.writeString(path, json);
    }

    private static void writeDoc(Path dir, String id, String text) throws IOException {
        Files.writeString(dir.resolve(id + ".txt"), text);
    }

    private static void writeOutput(Path dir, String id) throws IOException {
        String json = """
                {
                  "document_id": "%s",
                  "catalog_version": "test-1.0",
                  "flags": ["no_adverse_event"],
                  "cases": []
                }
                """.formatted(id);
        Files.writeString(dir.resolve(id + ".json"), json);
    }
}
