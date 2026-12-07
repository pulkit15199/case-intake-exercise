package com.casintake.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

/**
 * Unit tests for DocumentService's raw-read contract.
 *
 * The pipeline computes Unicode code-point offsets while reading documents with a
 * binary channel (Files.readAllBytes).  The API must return the same byte sequence
 * or the reviewer's click-to-select offsets will be wrong.  These tests pin the
 * exact newline guarantee: CRLF files stay CRLF, LF files stay LF — no translation
 * in either direction.
 */
@ExtendWith(MockitoExtension.class)
class DocumentServiceTest {

    @InjectMocks DocumentService service;

    /** Props mock is injected by Mockito; only the path getters are stubbed. */
    @Mock ApiProperties props;

    /**
     * ObjectMapper mock is injected so Mockito can satisfy the @Autowired field.
     * The newline tests never reach extraction-JSON parsing (the out/ directory
     * is empty), so no behaviour needs to be configured.
     */
    @Mock com.fasterxml.jackson.databind.ObjectMapper mapper;

    // ── readRaw: direct unit tests ────────────────────────────────────────────

    @Test
    void readRaw_crlfFileReturnsCrlf(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("crlf.txt");
        // Write exact bytes — no platform translation through Files.write(Path, byte[])
        Files.write(file, "line1\r\nline2".getBytes(StandardCharsets.UTF_8));

        String result = DocumentService.readRaw(file);

        assertThat(result)
                .as("CRLF bytes on disk must survive readRaw unchanged")
                .isEqualTo("line1\r\nline2");
    }

    @Test
    void readRaw_lfFileReturnsLf(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("lf.txt");
        Files.write(file, "line1\nline2".getBytes(StandardCharsets.UTF_8));

        String result = DocumentService.readRaw(file);

        assertThat(result)
                .as("LF-only bytes must not have CR inserted by readRaw")
                .isEqualTo("line1\nline2");
    }

    @Test
    void readRaw_crlfFileDoesNotLoseCr(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("crlf2.txt");
        Files.write(file, "a\r\nb\r\nc".getBytes(StandardCharsets.UTF_8));

        String result = DocumentService.readRaw(file);

        assertThat(result).contains("\r\n");
        // Specifically: no CR should have been stripped to produce bare \n
        long crCount = result.chars().filter(c -> c == '\r').count();
        assertThat(crCount).isEqualTo(2);
    }

    @Test
    void readRaw_lfFileDoesNotGainCr(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("lf2.txt");
        Files.write(file, "a\nb\nc".getBytes(StandardCharsets.UTF_8));

        String result = DocumentService.readRaw(file);

        assertThat(result).doesNotContain("\r");
    }

    // ── getDocument: end-to-end newline tests ─────────────────────────────────

    @Test
    void getDocument_crlfFileTextIsReturnedWithCrlfIntact(@TempDir Path root) throws Exception {
        Path docsDir = root.resolve("docs");
        Path outDir  = root.resolve("out");
        Files.createDirectories(docsDir);
        Files.createDirectories(outDir);

        // Write a document with CRLF line endings using raw bytes
        Files.write(docsDir.resolve("D99.txt"),
                "Subject: Test\r\n\r\nPatient line.\r\n".getBytes(StandardCharsets.UTF_8));

        when(props.getDocumentsPath()).thenReturn(docsDir.toString());
        when(props.getOutPath()).thenReturn(outDir.toString());

        DocumentDetail detail = service.getDocument("D99");

        assertThat(detail.text())
                .as("CRLF in source file must be present in the API response text")
                .contains("\r\n");
        assertThat(detail.text())
                .as("Text must match the file bytes exactly")
                .isEqualTo("Subject: Test\r\n\r\nPatient line.\r\n");
    }

    @Test
    void getDocument_lfFileTextHasNoCrAdded(@TempDir Path root) throws Exception {
        Path docsDir = root.resolve("docs");
        Path outDir  = root.resolve("out");
        Files.createDirectories(docsDir);
        Files.createDirectories(outDir);

        // Write a document with LF-only line endings
        Files.write(docsDir.resolve("D98.txt"),
                "Subject: LF test\n\nPatient line.\n".getBytes(StandardCharsets.UTF_8));

        when(props.getDocumentsPath()).thenReturn(docsDir.toString());
        when(props.getOutPath()).thenReturn(outDir.toString());

        DocumentDetail detail = service.getDocument("D98");

        assertThat(detail.text())
                .as("No CR must be added when the source file uses LF-only endings")
                .doesNotContain("\r");
        assertThat(detail.text())
                .as("Text must match the file bytes exactly")
                .isEqualTo("Subject: LF test\n\nPatient line.\n");
    }
}
