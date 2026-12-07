package com.casintake.pipeline;

import com.casintake.catalog.CatalogField;
import com.casintake.catalog.CatalogLoader;
import com.casintake.catalog.CatalogSection;
import com.casintake.catalog.CatalogTestSupport;
import com.casintake.catalog.FieldCatalog;
import com.casintake.catalog.FieldOption;
import com.casintake.catalog.FieldType;
import com.casintake.llm.ModelResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.IntNode;
import com.fasterxml.jackson.databind.node.TextNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class AssemblerWriterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    // ── minimal test catalog ──────────────────────────────────────────────────

    /** One coded field, one integer field, one string field. */
    private static final FieldCatalog MINI = new FieldCatalog(
            "test-1.0",
            List.of("high", "medium", "low"),
            List.of(new CatalogSection("s", "S")),
            List.of(
                new CatalogField("coded_field", "Coded", "s", FieldType.CODED,
                        List.of(new FieldOption("alpha", "Alpha"),
                                new FieldOption("beta", "Beta")),
                        null, null),
                new CatalogField("int_field", "Integer", "s", FieldType.INTEGER,
                        List.of(), null, null),
                new CatalogField("str_field", "String", "s", FieldType.STRING,
                        List.of(), null, null)
            )
    );

    private static final String MINI_DOC =
            "The patient received alpha treatment and was aged 42 and had condition beta.";

    // ── D01 integration test ──────────────────────────────────────────────────

    @Test
    void d01_fullPipeline_matchesExampleValuesAndOffsets(@TempDir Path outDir) throws Exception {
        Path d01 = Path.of("../documents/D01.txt");
        assumeTrue(Files.exists(d01), "Skipping: ../documents/D01.txt not found");

        FieldCatalog catalog     = new CatalogLoader(MAPPER).load(CatalogTestSupport.REAL_CATALOG);
        String       doc         = Files.readString(d01, StandardCharsets.UTF_8);

        // Load fake reply from test resources
        var replyUrl = getClass().getClassLoader().getResource("fake-replies/D01-fake-reply.json");
        assertThat(replyUrl).as("fake-replies/D01-fake-reply.json must be on classpath").isNotNull();
        String replyText = new String(replyUrl.openStream().readAllBytes(), StandardCharsets.UTF_8);

        ExtractionResult parsed = new ResponseParser(MAPPER)
                .parse(new ModelResponse(replyText, "test/stub-model"));

        AssembledDocument assembled = new CaseAssembler(catalog, doc)
                .assemble("D01", parsed, "test/stub-model");

        new OutputWriter(outDir).write(assembled, catalog);

        Path written = outDir.resolve("D01.json");
        assertThat(written).exists();
        JsonNode out = MAPPER.readTree(written.toFile());

        // Top-level structure
        assertThat(out.path("document_id").asText()).isEqualTo("D01");
        assertThat(out.path("catalog_version").asText()).isEqualTo("1.0");
        assertThat(out.path("cases").size()).isEqualTo(1);

        JsonNode fields = out.path("cases").get(0).path("fields");

        // Values from the EXAMPLE output
        assertThat(fields.path("patient_initials").path("value").asText()).isEqualTo("MK");
        assertThat(fields.path("patient_age_years").path("value").asInt()).isEqualTo(54);
        assertThat(fields.path("patient_sex").path("value").asText()).isEqualTo("female");
        assertThat(fields.path("suspect_drug_name").path("value").asText()).isEqualTo("amoxicillin");
        assertThat(fields.path("suspect_drug_dose_value").path("value").asInt()).isEqualTo(500);
        assertThat(fields.path("suspect_drug_dose_unit").path("value").asText()).isEqualTo("mg");
        assertThat(fields.path("event_outcome").path("value").asText()).isEqualTo("recovered");
        assertThat(fields.path("reporter_type").path("value").asText()).isEqualTo("physician");
        assertThat(fields.path("report_date").path("value").asText()).isEqualTo("2026-03-10");
        assertThat(fields.path("country").path("value").asText()).isEqualTo("GB");

        // All fields must be present and extracted (or status must be declared)
        assertThat(fields.path("patient_initials").path("status").asText()).isEqualTo("extracted");
        assertThat(fields.path("concomitant_drugs").path("status").asText()).isEqualTo("extracted");

        // Provenance offsets for quotes without trailing-period complications
        // report_date: "Date: 10 March 2026" → (68, 87) per EXAMPLE
        checkProvenance(fields, "report_date",          68,   87);
        // country: "Leeds, United Kingdom" → (45, 66)
        checkProvenance(fields, "country",              45,   66);
        // suspect_drug_name: "amoxicillin 500 mg capsules" → (373, 400)
        checkProvenance(fields, "suspect_drug_name",   373,  400);
        // suspect_drug_route: "one capsule orally three times daily" → (402, 438)
        checkProvenance(fields, "suspect_drug_route",  402,  438);
        // patient_age_years: "54-year-old" → (288, 299)
        checkProvenance(fields, "patient_age_years",   288,  299);
    }

    private static void checkProvenance(JsonNode fields, String fieldId, int start, int end) {
        JsonNode prov = fields.path(fieldId).path("provenance").get(0);
        assertThat(prov.path("start").asInt())
                .as("start of %s", fieldId).isEqualTo(start);
        assertThat(prov.path("end").asInt())
                .as("end of %s", fieldId).isEqualTo(end);
    }

    // ── invalid value → unknown ───────────────────────────────────────────────

    @Test
    void invalidValue_becomesUnknownWithReason(@TempDir Path outDir) throws Exception {
        // "BOGUS" is not in the coded field's options
        ExtractionResult parsed = singleFieldResult("coded_field",
                new FieldResult(FieldStatus.EXTRACTED, new TextNode("BOGUS"), "high",
                        List.of("alpha treatment"), null));

        AssembledDocument assembled = assemble(parsed, outDir);
        JsonNode fieldNode = readField(outDir, "coded_field");

        assertThat(fieldNode.path("status").asText()).isEqualTo("unknown");
        assertThat(fieldNode.path("note").asText()).contains("not an option code");
        assertThat(fieldNode.has("value")).isFalse();
        assertThat(fieldNode.has("provenance")).isFalse();
    }

    // ── short quote expands to neighbouring word ─────────────────────────────

    @Test
    void shortQuote_expandsToPrecedingWord_fieldBecomesExtracted(@TempDir Path outDir) throws Exception {
        // "mg" (2 chars) is in MINI_DOC as "50 mg" — it must expand to the preceding word
        // MINI_DOC = "The patient received alpha treatment and was aged 42 and had condition beta."
        // We need a doc that actually contains "mg" preceded by a number.
        String mgDoc = "Patient received 500 mg of the compound.";
        //                              ^ "500 mg" at [17,23)

        Map<String, FieldResult> allFields = new java.util.LinkedHashMap<>();
        for (var cf : MINI.fields()) {
            allFields.put(cf.id(), cf.id().equals("str_field")
                    ? new FieldResult(FieldStatus.EXTRACTED, new TextNode("mg"), "high",
                            List.of("mg"), null)       // ← short quote
                    : new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        }
        ExtractionResult parsed = new ExtractionResult(List.of(),
                List.of(new CaseResult(0, null, allFields)));

        AssembledDocument doc = new CaseAssembler(MINI, mgDoc).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(doc, MINI);

        JsonNode fieldNode = readField(outDir, "str_field");

        // Field must be extracted, not unknown
        assertThat(fieldNode.path("status").asText()).isEqualTo("extracted");

        // Provenance must use the expanded quote "500 mg", not the bare "mg"
        String quote = fieldNode.path("provenance").get(0).path("quote").asText();
        assertThat(quote).isEqualTo("500 mg");
    }

    @Test
    void shortQuoteNotInDocument_fieldBecomesUnknownWithSpecificNote(@TempDir Path outDir) throws Exception {
        // "xy" (2 chars) is not in MINI_DOC → cannot expand → unknown with note
        Map<String, FieldResult> allFields = new java.util.LinkedHashMap<>();
        for (var cf : MINI.fields()) {
            allFields.put(cf.id(), cf.id().equals("str_field")
                    ? new FieldResult(FieldStatus.EXTRACTED, new TextNode("xy"), "high",
                            List.of("xy"), null)
                    : new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        }
        ExtractionResult parsed = new ExtractionResult(List.of(),
                List.of(new CaseResult(0, null, allFields)));

        AssembledDocument doc = new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(doc, MINI);

        JsonNode fieldNode = readField(outDir, "str_field");
        assertThat(fieldNode.path("status").asText()).isEqualTo("unknown");
        // Note must name the rejected quote and say "not found"
        assertThat(fieldNode.path("note").asText()).contains("quote not found");
        assertThat(fieldNode.path("note").asText()).contains("\"xy\"");
    }

    @Test
    void longQuoteNotInDocument_noteNowSaysNotFound(@TempDir Path outDir) throws Exception {
        // Previously the not-found quote was silently dropped. Now it must be named.
        ExtractionResult parsed = singleFieldResult("str_field",
                new FieldResult(FieldStatus.EXTRACTED, new TextNode("some value"), "high",
                        List.of("nothing here at all in document"), null));

        AssembledDocument doc = assemble(parsed, outDir);
        JsonNode fieldNode = readField(outDir, "str_field");

        assertThat(fieldNode.path("status").asText()).isEqualTo("unknown");
        // Both the generic summary AND the specific reason must appear
        assertThat(fieldNode.path("note").asText()).contains("no locatable quote");
        assertThat(fieldNode.path("note").asText()).contains("quote not found");
    }

    // ── quote not in document → unknown ──────────────────────────────────────

    @Test
    void quoteNotInDocument_fieldBecomesUnknown(@TempDir Path outDir) throws Exception {
        // "nothing here" does not appear in MINI_DOC
        ExtractionResult parsed = singleFieldResult("str_field",
                new FieldResult(FieldStatus.EXTRACTED, new TextNode("some value"), "high",
                        List.of("nothing here at all in document"), null));

        AssembledDocument assembled = assemble(parsed, outDir);
        JsonNode fieldNode = readField(outDir, "str_field");

        assertThat(fieldNode.path("status").asText()).isEqualTo("unknown");
        // Generic summary present, and specific reason names the quote
        assertThat(fieldNode.path("note").asText()).contains("no locatable quote");
        assertThat(fieldNode.path("note").asText()).contains("quote not found");
    }

    // ── missing confidence → unknown ──────────────────────────────────────────

    @Test
    void missingConfidence_fieldBecomesUnknown(@TempDir Path outDir) throws Exception {
        ExtractionResult parsed = singleFieldResult("coded_field",
                new FieldResult(FieldStatus.EXTRACTED, new TextNode("alpha"), null,
                        List.of("alpha treatment"), null));

        JsonNode fieldNode = readField(outDir, "coded_field", assemble(parsed, outDir));

        assertThat(fieldNode.path("status").asText()).isEqualTo("unknown");
        assertThat(fieldNode.path("note").asText()).contains("confidence not returned by model");
    }

    // ── omitted field → unknown ───────────────────────────────────────────────

    @Test
    void omittedField_becomesUnknownWithNote(@TempDir Path outDir) throws Exception {
        // Reply has coded_field and int_field but NOT str_field
        Map<String, FieldResult> fieldMap = Map.of(
                "coded_field", new FieldResult(FieldStatus.EXTRACTED, new TextNode("alpha"), "high",
                        List.of("alpha treatment"), null),
                "int_field",   new FieldResult(FieldStatus.EXTRACTED, new IntNode(42), "high",
                        List.of("aged 42"), null)
        );
        ExtractionResult parsed = new ExtractionResult(List.of(),
                List.of(new CaseResult(0, null, fieldMap)));
        AssembledDocument assembled = new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(assembled, MINI);

        JsonNode fieldNode = readField(outDir, "str_field");
        assertThat(fieldNode.path("status").asText()).isEqualTo("unknown");
        assertThat(fieldNode.path("note").asText()).isEqualTo("not returned by model");
    }

    // ── no-case document ──────────────────────────────────────────────────────

    @Test
    void noCaseDocument_outputHasEmptyCasesArray(@TempDir Path outDir) throws Exception {
        ExtractionResult parsed = new ExtractionResult(
                List.of(Flags.NO_ADVERSE_EVENT), List.of());
        new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(
                new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m"),
                MINI);

        JsonNode out = MAPPER.readTree(outDir.resolve("TEST.json").toFile());
        assertThat(out.path("cases").size()).isEqualTo(0);
        assertThat(out.path("flags").get(0).asText()).isEqualTo(Flags.NO_ADVERSE_EVENT);
    }

    // ── two cases ─────────────────────────────────────────────────────────────

    @Test
    void twoCases_bothAssembledAndIndexed(@TempDir Path outDir) throws Exception {
        Map<String, FieldResult> caseAFields = Map.of(
                "coded_field", new FieldResult(FieldStatus.EXTRACTED, new TextNode("alpha"), "high",
                        List.of("alpha treatment"), null),
                "int_field",   new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null),
                "str_field",   new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        Map<String, FieldResult> caseBFields = Map.of(
                "coded_field", new FieldResult(FieldStatus.EXTRACTED, new TextNode("beta"), "medium",
                        List.of("condition beta"), null),
                "int_field",   new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null),
                "str_field",   new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));

        ExtractionResult parsed = new ExtractionResult(
                List.of(Flags.MULTIPLE_PATIENTS),
                List.of(new CaseResult(0, "Patient A", caseAFields),
                        new CaseResult(1, "Patient B", caseBFields)));

        new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(
                new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m"),
                MINI);

        JsonNode out = MAPPER.readTree(outDir.resolve("TEST.json").toFile());
        assertThat(out.path("cases").size()).isEqualTo(2);
        assertThat(out.path("cases").get(0).path("case_index").asInt()).isEqualTo(0);
        assertThat(out.path("cases").get(1).path("case_index").asInt()).isEqualTo(1);
        assertThat(out.path("cases").get(0).path("fields")
                .path("coded_field").path("value").asText()).isEqualTo("alpha");
        assertThat(out.path("cases").get(1).path("fields")
                .path("coded_field").path("value").asText()).isEqualTo("beta");
    }

    // ── duplicate quote → note, still extracted ──────────────────────────────

    @Test
    void duplicateQuote_addsNoteButRemainsExtracted(@TempDir Path outDir) throws Exception {
        // "alpha" appears twice in MINI_DOC ("alpha treatment" and no second time…
        // so use a custom doc with "drug drug"
        String twoHitDoc  = "She took drug daily. The drug helped.";
        //                    "drug" appears at index 9 (first "drug") and 25 (second "drug")
        Map<String, FieldResult> allFields = new java.util.LinkedHashMap<>();
        for (var cf : MINI.fields()) {
            String quote = cf.id().equals("str_field") ? "drug" : null;
            allFields.put(cf.id(), cf.id().equals("str_field")
                    ? new FieldResult(FieldStatus.EXTRACTED, new TextNode("drug"), "high",
                            List.of("drug"), null)
                    : new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        }
        ExtractionResult parsed = new ExtractionResult(List.of(),
                List.of(new CaseResult(0, null, allFields)));

        AssembledDocument doc = new CaseAssembler(MINI, twoHitDoc).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(doc, MINI);

        JsonNode fieldNode = readField(outDir, "str_field");
        // Field must still be extracted, not downgraded to unknown
        assertThat(fieldNode.path("status").asText()).isEqualTo("extracted");
        // Note must mention the occurrence count
        assertThat(fieldNode.path("note").asText()).contains("2 times");
    }

    // ── dropped-catalog ids flag names the ids ────────────────────────────────

    @Test
    void droppedCatalogIds_flagNamesTheIds(@TempDir Path outDir) throws Exception {
        // Include an extra field that is not in MINI catalog
        Map<String, FieldResult> allFields = new java.util.LinkedHashMap<>();
        for (var cf : MINI.fields()) {
            allFields.put(cf.id(),
                    new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        }
        allFields.put("ghost_field_one",
                new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        allFields.put("ghost_field_two",
                new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        ExtractionResult parsed = new ExtractionResult(List.of(),
                List.of(new CaseResult(0, null, allFields)));

        AssembledDocument doc = new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(doc, MINI);

        JsonNode out = MAPPER.readTree(outDir.resolve("TEST.json").toFile());
        // The flag must exist and name both dropped ids
        boolean flagFound = false;
        for (JsonNode flag : out.path("flags")) {
            String s = flag.asText();
            if (s.contains("ghost_field_one") && s.contains("ghost_field_two")) {
                flagFound = true;
            }
        }
        assertThat(flagFound).as("flag must name the dropped field ids").isTrue();
    }



    /** Builds an ExtractionResult with a single case containing the given field. */
    private ExtractionResult singleFieldResult(String fieldId, FieldResult fieldResult) {
        // Fill the remaining MINI fields with UNKNOWN so the assembler has them all
        Map<String, FieldResult> allFields = new java.util.LinkedHashMap<>();
        for (var cf : MINI.fields()) {
            allFields.put(cf.id(), cf.id().equals(fieldId)
                    ? fieldResult
                    : new FieldResult(FieldStatus.UNKNOWN, null, null, List.of(), null));
        }
        return new ExtractionResult(List.of(), List.of(new CaseResult(0, null, allFields)));
    }

    private AssembledDocument assemble(ExtractionResult parsed, Path outDir) throws Exception {
        AssembledDocument doc = new CaseAssembler(MINI, MINI_DOC).assemble("TEST", parsed, "m");
        new OutputWriter(outDir).write(doc, MINI);
        return doc;
    }

    private JsonNode readField(Path outDir, String fieldId) throws Exception {
        return readField(outDir, fieldId, null);
    }

    private JsonNode readField(Path outDir, String fieldId, AssembledDocument ignored) throws Exception {
        JsonNode out = MAPPER.readTree(outDir.resolve("TEST.json").toFile());
        return out.path("cases").get(0).path("fields").path(fieldId);
    }
}
