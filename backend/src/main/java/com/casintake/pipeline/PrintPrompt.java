package com.casintake.pipeline;

import com.casintake.catalog.CatalogLoader;
import com.casintake.catalog.FieldCatalog;
import com.casintake.llm.ModelRequest;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Standalone utility that renders the full prompt for one document and writes it to
 * {@code ../scratch/prompt-<id>.txt} (git-ignored).  Useful for inspecting exactly what
 * the model will see before or after a pipeline run.
 *
 * <p>Run from {@code backend/} with:
 * <pre>
 *   ./mvnw exec:java -Dexec.mainClass=com.casintake.pipeline.PrintPrompt -Dexec.args=D01
 * </pre>
 * When the pipeline Runner is added this will become {@code --print-prompt D01} instead.
 */
public class PrintPrompt {

    public static void main(String[] args) throws Exception {
        String documentId = args.length > 0 ? args[0] : "D01";

        Path catalogPath = Path.of("../catalog/field_catalog.json");
        Path docPath     = Path.of("../documents/" + documentId + ".txt");

        if (!Files.exists(catalogPath)) {
            System.err.println("ERROR: catalog not found at "
                    + catalogPath.toAbsolutePath().normalize());
            System.exit(1);
        }
        if (!Files.exists(docPath)) {
            System.err.println("ERROR: document not found at "
                    + docPath.toAbsolutePath().normalize());
            System.exit(1);
        }

        FieldCatalog catalog      = new CatalogLoader(new ObjectMapper()).load(catalogPath);
        String       documentText = Files.readString(docPath);
        ModelRequest request      = new PromptBuilder(catalog).build(documentId, documentText);

        Path outputDir  = Path.of("../scratch");
        Files.createDirectories(outputDir);
        Path outputFile = outputDir.resolve("prompt-" + documentId + ".txt");

        ObjectMapper pretty = new ObjectMapper();
        String rendered =
                "=== SYSTEM INSTRUCTION (" + request.systemInstruction().length() + " chars) ===\n\n"
                + request.systemInstruction()
                + "\n\n=== USER CONTENT (" + request.userContent().length() + " chars) ===\n\n"
                + request.userContent()
                + "\n\n=== RESPONSE SCHEMA (" + request.responseSchema().length() + " chars) ===\n\n"
                + pretty.writerWithDefaultPrettyPrinter()
                        .writeValueAsString(pretty.readTree(request.responseSchema()));

        Files.writeString(outputFile, rendered);
        System.out.println("Prompt written to: " + outputFile.toAbsolutePath().normalize());
    }
}
