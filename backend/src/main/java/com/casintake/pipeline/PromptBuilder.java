package com.casintake.pipeline;

import com.casintake.catalog.CatalogField;
import com.casintake.catalog.FieldCatalog;
import com.casintake.catalog.FieldValidation;
import com.casintake.llm.ModelRequest;
import com.casintake.llm.Purpose;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

/**
 * Builds a {@link ModelRequest} for one document from the catalog and document text.
 * The generic extraction rules come from the classpath resource {@value #SYSTEM_PROMPT_PATH};
 * the field-specific section is rendered at runtime from the catalog so no field id,
 * option code, or validation rule is ever hardcoded in this class.
 */
public class PromptBuilder {

    static final String DOCUMENT_BEGIN = "=== BEGIN DOCUMENT ===";
    static final String DOCUMENT_END   = "=== END DOCUMENT ===";

    private static final String SYSTEM_PROMPT_PATH = "prompts/system.md";

    private final FieldCatalog catalog;
    private final String systemPromptBase;
    private final ResponseSchemaBuilder schemaBuilder;

    public PromptBuilder(FieldCatalog catalog) {
        this.catalog = catalog;
        this.systemPromptBase = loadSystemPrompt();
        this.schemaBuilder = new ResponseSchemaBuilder(catalog);
    }

    /**
     * Builds an EXTRACT {@link ModelRequest} for the given document.
     *
     * @param documentId   the document id used to key the fixture and the output file
     * @param documentText the full raw text of the document
     */
    public ModelRequest build(String documentId, String documentText) {
        String systemInstruction = systemPromptBase + "\n\n" + renderCatalog();
        String userContent       = buildUserContent(documentText);
        String responseSchema    = schemaBuilder.build();
        return new ModelRequest(documentId, Purpose.EXTRACT,
                                systemInstruction, userContent, responseSchema);
    }

    // ── system instruction ────────────────────────────────────────────────────

    private String loadSystemPrompt() {
        try (InputStream stream = getClass().getClassLoader()
                                            .getResourceAsStream(SYSTEM_PROMPT_PATH)) {
            if (stream == null) {
                throw new IllegalStateException(
                        "Cannot find " + SYSTEM_PROMPT_PATH + " on the classpath. "
                        + "Ensure src/main/resources/prompts/system.md is present.");
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to load " + SYSTEM_PROMPT_PATH, e);
        }
    }

    /**
     * Renders the catalog as the second section of the system instruction.
     * Everything written here — field ids, option codes, confidence levels, guidance —
     * is read from the catalog at runtime.
     */
    private String renderCatalog() {
        StringBuilder sb = new StringBuilder();
        sb.append("## Field Definitions\n\n");
        sb.append("Extract the following fields for every case. ");
        sb.append("Every field must be present in every case.\n\n");
        sb.append("Allowed confidence levels: ");
        sb.append(String.join(", ", catalog.confidenceLevels()));
        sb.append("\n\n---\n\n");

        for (CatalogField field : catalog.fields()) {
            sb.append("**").append(field.id()).append("**")
              .append(" — ").append(field.label()).append("\n");
            sb.append("Section: ").append(field.section())
              .append(" | Type: ").append(field.type().name().toLowerCase().replace('_', '-'))
              .append("\n");

            if (!field.options().isEmpty()) {
                String opts = field.options().stream()
                        .map(o -> o.code() + " (" + o.label() + ")")
                        .collect(Collectors.joining(" | "));
                sb.append("Options: ").append(opts).append("\n");
            }

            if (field.validation() != null) {
                FieldValidation v = field.validation();
                if (v.pattern() != null) {
                    sb.append("Validation — pattern: ").append(v.pattern()).append("\n");
                }
                if (v.min() != null) {
                    sb.append("Validation — min: ").append(v.min()).append("\n");
                }
                if (v.max() != null) {
                    sb.append("Validation — max: ").append(v.max()).append("\n");
                }
            }

            if (field.guidance() != null && !field.guidance().isBlank()) {
                sb.append("Guidance: ").append(field.guidance()).append("\n");
            }

            sb.append("\n");
        }

        return sb.toString();
    }

    // ── user content ──────────────────────────────────────────────────────────

    private String buildUserContent(String documentText) {
        return DOCUMENT_BEGIN + "\n"
                + documentText + "\n"
                + DOCUMENT_END + "\n\n"
                + "Extract the structured data from the document above "
                + "and return JSON matching the response schema.";
    }
}
