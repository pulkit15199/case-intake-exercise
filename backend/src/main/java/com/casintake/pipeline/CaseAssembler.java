package com.casintake.pipeline;

import com.casintake.catalog.CatalogField;
import com.casintake.catalog.FieldCatalog;
import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Transforms a parsed {@link ExtractionResult} into a fully assembled {@link AssembledDocument}.
 * For every catalog field in every case it: validates the value, locates each quote in the
 * document text, and downgrades to {@code UNKNOWN} (with a precise note) if any requirement
 * — confidence present, value valid, at least one locatable quote — is not met.
 */
public class CaseAssembler {

    private final FieldCatalog catalog;
    private final String documentText;
    private final QuoteLocator locator;
    private final FieldValidator validator;

    public CaseAssembler(FieldCatalog catalog, String documentText) {
        this.catalog      = catalog;
        this.documentText = documentText;
        this.locator      = new QuoteLocator();
        this.validator    = new FieldValidator();
    }

    /**
     * Assembles {@code parsed} into an {@link AssembledDocument} with the given
     * {@code documentId} and {@code model} string.
     * Fields in the model reply that are not in the catalog are dropped and noted in
     * a document-level flag.
     */
    public AssembledDocument assemble(String documentId, ExtractionResult parsed, String model) {
        List<String> flags = new ArrayList<>(parsed.flags());

        // Collect catalog ids for quick lookup
        Map<String, CatalogField> catalogIndex = catalog.fieldIndex();

        List<AssembledCase> cases = new ArrayList<>();
        for (int i = 0; i < parsed.cases().size(); i++) {
            cases.add(assembleCase(parsed.cases().get(i), i, catalogIndex, flags));
        }

        return new AssembledDocument(documentId, catalog.catalogVersion(), model, flags, cases);
    }

    // ── case assembly ─────────────────────────────────────────────────────────

    private AssembledCase assembleCase(CaseResult caseResult, int assignedIndex,
                                       Map<String, CatalogField> catalogIndex,
                                       List<String> docFlags) {
        // Report fields in the reply that are not in the catalog
        List<String> extra = caseResult.fields().keySet().stream()
                .filter(id -> !catalogIndex.containsKey(id))
                .sorted()
                .toList();
        if (!extra.isEmpty()) {
            docFlags.add("unknown_fields_dropped: " + String.join(", ", extra));
        }

        // Produce every catalog field in catalog definition order
        Map<String, AssembledField> fields = new LinkedHashMap<>();
        for (CatalogField catalogField : catalog.fields()) {
            FieldResult fieldResult = caseResult.fields().get(catalogField.id());
            AssembledField assembled = (fieldResult == null)
                    ? unknownField("not returned by model")
                    : assembleField(catalogField, fieldResult);
            fields.put(catalogField.id(), assembled);
        }

        return new AssembledCase(assignedIndex, caseResult.label(), fields);
    }

    // ── field assembly ────────────────────────────────────────────────────────

    private AssembledField assembleField(CatalogField catalogField, FieldResult fieldResult) {
        return switch (fieldResult.status()) {
            case UNKNOWN  -> new AssembledField(FieldStatus.UNKNOWN,   null, null, List.of(), fieldResult.note());
            case CONFLICT -> new AssembledField(FieldStatus.CONFLICT,  null, null, List.of(), fieldResult.note());
            case EXTRACTED -> assembleExtracted(catalogField, fieldResult);
        };
    }

    private AssembledField assembleExtracted(CatalogField catalogField, FieldResult fieldResult) {
        // 1. Confidence must be present
        if (fieldResult.confidence() == null || fieldResult.confidence().isBlank()) {
            return unknownField("confidence not returned by model");
        }

        // 2. Value must exist and pass catalog validation
        JsonNode value = fieldResult.value();
        if (value == null) {
            return unknownField("extracted status has no value");
        }
        Optional<String> validationError = validator.validate(catalogField, value);
        if (validationError.isPresent()) {
            return unknownField("invalid value: " + validationError.get());
        }

        // 3. Locate quotes; drop any that cannot be found in the document.
        //    When a quote occurs more than once, record a note (not a failure) and
        //    take the first occurrence — the caller can ask the model for more context.
        List<Provenance> provenance = new ArrayList<>();
        List<String> noteChunks = new ArrayList<>();
        if (fieldResult.note() != null && !fieldResult.note().isBlank()) {
            noteChunks.add(fieldResult.note());
        }
        for (String modelQuote : fieldResult.quotes()) {
            String normQ = QuoteLocator.norm(modelQuote);
            if (normQ.isEmpty()) continue;

            if (normQ.length() < 3) {
                // Quote is too short to pass the checker — try expanding it to the
                // surrounding whitespace-separated words (at most 2 extra words,
                // preceding word preferred).
                Optional<Location> expanded = locator.locateExpanding(documentText, modelQuote);
                if (expanded.isEmpty()) {
                    noteChunks.add("quote not found: \"" + modelQuote + "\"");
                    continue;
                }
                int javaStart   = Character.offsetByCodePoints(documentText, 0, expanded.get().start());
                int javaEnd     = Character.offsetByCodePoints(documentText, 0, expanded.get().end());
                String docSlice = documentText.substring(javaStart, javaEnd);
                if (QuoteLocator.norm(docSlice).length() < 3) {
                    // Could not reach minimum length within the two-word expansion budget.
                    noteChunks.add("quote too short: \"" + modelQuote + "\"");
                    continue;
                }
                provenance.add(new Provenance(docSlice, expanded.get().start(), expanded.get().end()));
                continue;
            }

            // Normal path: quote meets minimum length.
            int occurrences = locator.countOccurrences(documentText, modelQuote);
            if (occurrences > 1) {
                noteChunks.add("quote occurs " + occurrences
                        + " times in document; first occurrence used");
            }
            Optional<Location> loc = locator.locate(documentText, modelQuote);
            if (loc.isPresent()) {
                // Provenance quote is the ACTUAL text slice from the document
                int javaStart   = Character.offsetByCodePoints(documentText, 0, loc.get().start());
                int javaEnd     = Character.offsetByCodePoints(documentText, 0, loc.get().end());
                String docSlice = documentText.substring(javaStart, javaEnd);
                provenance.add(new Provenance(docSlice, loc.get().start(), loc.get().end()));
            } else {
                noteChunks.add("quote not found: \"" + modelQuote + "\"");
            }
        }

        if (provenance.isEmpty()) {
            // Build a note that names the specific rejection reasons (too short / not found).
            // Always prefix with the generic message so existing consumers still see it.
            List<String> allNotes = new ArrayList<>();
            allNotes.add("no locatable quote found");
            allNotes.addAll(noteChunks);
            return unknownField(String.join("; ", allNotes));
        }

        String combinedNote = noteChunks.isEmpty() ? null : String.join("; ", noteChunks);
        return new AssembledField(FieldStatus.EXTRACTED, value, fieldResult.confidence(),
                                  provenance, combinedNote);
    }

    private static AssembledField unknownField(String note) {
        return new AssembledField(FieldStatus.UNKNOWN, null, null, List.of(), note);
    }
}
