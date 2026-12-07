package com.casintake.pipeline;

import com.casintake.catalog.CatalogField;
import com.casintake.catalog.FieldCatalog;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Serialises an {@link AssembledDocument} to {@code <outBase>/<documentId>.json} following
 * {@code schema/extraction.schema.json}.
 * The write is atomic (temp file → rename) so a reader never sees a partial file.
 * Output is deterministic: fields follow catalog order, keys are written in a fixed sequence,
 * there are no timestamps or random values, so replays are byte-identical.
 */
public class OutputWriter {

    private final Path outBase;
    private final ObjectMapper mapper;

    public OutputWriter(Path outBase) {
        this.outBase = outBase;
        this.mapper  = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);
    }

    /**
     * Writes the document to {@code <outBase>/<documentId>.json} and returns the path.
     *
     * @throws IOException if writing or renaming fails
     */
    public Path write(AssembledDocument doc, FieldCatalog catalog) throws IOException {
        ObjectNode root = buildRoot(doc, catalog);
        Path dest = outBase.resolve(doc.documentId() + ".json");
        Files.createDirectories(dest.getParent());

        // Write to a temp file first; rename into place so the destination is never partial
        Path tmp = Files.createTempFile(dest.getParent(), ".out-", ".tmp");
        try {
            mapper.writer().writeValue(tmp.toFile(), root);
            Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
            throw e;
        }
        return dest;
    }

    // ── JSON construction ─────────────────────────────────────────────────────

    private ObjectNode buildRoot(AssembledDocument doc, FieldCatalog catalog) {
        ObjectNode root = mapper.createObjectNode();
        root.put("document_id",      doc.documentId());
        root.put("catalog_version",  doc.catalogVersion());
        if (doc.model() != null) root.put("model", doc.model());

        ArrayNode flagsNode = mapper.createArrayNode();
        doc.flags().forEach(flagsNode::add);
        root.set("flags", flagsNode);

        ArrayNode casesNode = mapper.createArrayNode();
        for (AssembledCase c : doc.cases()) {
            casesNode.add(buildCase(c, catalog));
        }
        root.set("cases", casesNode);
        return root;
    }

    private ObjectNode buildCase(AssembledCase c, FieldCatalog catalog) {
        ObjectNode caseNode = mapper.createObjectNode();
        caseNode.put("case_index", c.caseIndex());
        if (c.label() != null) caseNode.put("label", c.label());

        // Build fields in catalog definition order for deterministic output
        ObjectNode fieldsNode = mapper.createObjectNode();
        for (CatalogField catalogField : catalog.fields()) {
            AssembledField field = c.fields().get(catalogField.id());
            if (field != null) {
                fieldsNode.set(catalogField.id(), buildField(field));
            }
        }
        caseNode.set("fields", fieldsNode);
        return caseNode;
    }

    private ObjectNode buildField(AssembledField field) {
        ObjectNode node = mapper.createObjectNode();
        node.put("status", field.status().wireValue());

        if (field.status() == FieldStatus.EXTRACTED) {
            if (field.value() != null) {
                node.set("value", field.value());
            }
            node.put("confidence", field.confidence());

            ArrayNode provArr = mapper.createArrayNode();
            for (Provenance p : field.provenance()) {
                ObjectNode pNode = mapper.createObjectNode();
                pNode.put("quote", p.quote());
                pNode.put("start", p.start());
                pNode.put("end",   p.end());
                provArr.add(pNode);
            }
            node.set("provenance", provArr);
        }

        if (field.note() != null && !field.note().isBlank()) {
            node.put("note", field.note());
        }
        return node;
    }
}
