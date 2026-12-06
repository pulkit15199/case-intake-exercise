package com.casintake.pipeline;

import com.casintake.catalog.CatalogLoader;
import com.casintake.catalog.CatalogTestSupport;
import com.casintake.catalog.FieldCatalog;
import com.casintake.llm.ModelResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Writes ../out/D01.json using the fake reply so we can run the real checker on it.
 * Not a correctness assertion — that's in AssemblerWriterTest.
 * Run once, check the score, then remove or @Disabled this class.
 */
class ProduceD01OutputTest {

    @Test
    void writeD01Output() throws Exception {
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

        Path outDir = Path.of("../out");
        Files.createDirectories(outDir);
        Path written = new OutputWriter(outDir).write(assembled, catalog);
        System.out.println("Written: " + written.toAbsolutePath().normalize());
    }
}
