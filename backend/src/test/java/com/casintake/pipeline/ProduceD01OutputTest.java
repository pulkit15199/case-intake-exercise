package com.casintake.pipeline;

import com.casintake.catalog.CatalogLoader;
import com.casintake.catalog.CatalogTestSupport;
import com.casintake.catalog.FieldCatalog;
import com.casintake.llm.ModelResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Assembles D01 through the full parser → assembler → writer stack and prints the
 * output path so it can be fed to {@code tools/check.py} manually.
 *
 * <p>All output goes to a JUnit {@code @TempDir}: this test never writes to the
 * repository's {@code out/} folder.  To score the output, copy it out of the temp
 * directory that JUnit prints in the console, or run the real pipeline in replay mode.
 */
class ProduceD01OutputTest {

    @Test
    void writeD01OutputToTempDir(@TempDir Path outDir) throws Exception {
        Path d01 = Path.of("../documents/D01.txt");
        assumeTrue(Files.exists(d01), "Skipping: ../documents/D01.txt not found");

        ObjectMapper mapper   = new ObjectMapper();
        FieldCatalog catalog  = new CatalogLoader(mapper).load(CatalogTestSupport.REAL_CATALOG);
        String       doc      = Files.readString(d01, StandardCharsets.UTF_8);

        var url = getClass().getClassLoader().getResource("fake-replies/D01-fake-reply.json");
        assumeTrue(url != null, "Skipping: fake reply not found");
        String replyText = new String(url.openStream().readAllBytes(), StandardCharsets.UTF_8);

        ExtractionResult parsed = new ResponseParser(mapper)
                .parse(new ModelResponse(replyText, "fake/stub-model"));

        AssembledDocument assembled = new CaseAssembler(catalog, doc)
                .assemble("D01", parsed, "fake/stub-model");

        // Output goes to a JUnit temp dir — never to the repo's out/ folder
        Path written = new OutputWriter(outDir).write(assembled, catalog);
        System.out.println("D01 output (temp): " + written.toAbsolutePath().normalize());
        System.out.println("To score: python tools/check.py --catalog catalog/field_catalog.json "
                + "--answers answers --out \"" + outDir + "\" --docs documents");
    }
}
