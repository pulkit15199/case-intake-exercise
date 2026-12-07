package com.casintake.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Reads documents and their pipeline outputs from the filesystem.
 * All file access is read-only; paths come from {@link ApiProperties}.
 */
@Service
public class DocumentService {

    static final String OFFSET_NOTE = CatalogResponse.OFFSET_NOTE;

    @Autowired ApiProperties props;
    @Autowired ObjectMapper  mapper;

    // ── public API ────────────────────────────────────────────────────────────

    /**
     * Returns one {@link DocumentSummary} per {@code .txt} file in the documents
     * directory, sorted by document id.  Documents without an output file are
     * included with {@code caseCount=0} and a {@code "no_output_file"} flag.
     */
    public List<DocumentSummary> listDocuments() throws IOException {
        Path docsDir = Path.of(props.getDocumentsPath());
        Path outDir  = Path.of(props.getOutPath());

        if (!Files.isDirectory(docsDir)) return List.of();

        List<DocumentSummary> result = new ArrayList<>();
        try (var stream = Files.list(docsDir)) {
            List<Path> txts = stream
                    .filter(p -> p.getFileName().toString().endsWith(".txt"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList();

            for (Path docPath : txts) {
                String id    = idFromPath(docPath);
                String text  = readRaw(docPath);
                String title = extractTitle(text, id);

                Path outPath = outDir.resolve(id + ".json");
                if (Files.exists(outPath)) {
                    JsonNode out       = mapper.readTree(outPath.toFile());
                    int caseCount      = out.path("cases").size();
                    List<String> flags = new ArrayList<>();
                    for (JsonNode f : out.path("flags")) flags.add(f.asText());
                    result.add(new DocumentSummary(id, title, caseCount, flags));
                } else {
                    result.add(new DocumentSummary(id, title, 0, List.of("no_output_file")));
                }
            }
        }
        return result;
    }

    /**
     * Returns the full document text and its extraction output.
     *
     * @throws DocumentNotFoundException when no {@code .txt} file matches {@code id}
     */
    public DocumentDetail getDocument(String id) throws IOException {
        Path docsDir = Path.of(props.getDocumentsPath());
        Path docPath = docsDir.resolve(id + ".txt");

        // Double-check: even though the ID pattern rejects traversal characters,
        // confirm the resolved path stays within the documents directory.
        if (!docPath.normalize().startsWith(docsDir.normalize())) {
            throw new DocumentNotFoundException("Document '" + id + "' does not exist");
        }
        if (!Files.exists(docPath)) {
            throw new DocumentNotFoundException("Document '" + id + "' does not exist");
        }

        // Read bytes directly — no newline translation — so char offsets stay valid
        String text = readRaw(docPath);

        Path outPath = Path.of(props.getOutPath()).resolve(id + ".json");
        JsonNode extraction = Files.exists(outPath)
                ? mapper.readTree(outPath.toFile())
                : null;

        return new DocumentDetail(id, text, OFFSET_NOTE, extraction);
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * Reads a file as raw UTF-8 bytes with no newline translation.
     *
     * <p>{@code Files.readAllBytes} opens a binary {@code FileChannel}, so the
     * byte sequence on disk is returned verbatim — {@code \r\n} stays {@code \r\n},
     * {@code \n} stays {@code \n}.  The explicit {@code StandardCharsets.UTF_8}
     * argument to {@code new String} ensures the charset is never guessed from
     * the platform default.
     *
     * <p>Do <em>not</em> replace this with {@code Files.readString},
     * {@code BufferedReader}, {@code InputStreamReader}, or any Spring resource
     * helper: those may silently translate newlines on some JDK versions or
     * platform configurations, breaking the Unicode code-point offsets that the
     * checker uses to verify provenance.
     */
    static String readRaw(Path path) throws IOException {
        byte[] bytes = Files.readAllBytes(path);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static String idFromPath(Path path) {
        String name = path.getFileName().toString();
        return name.endsWith(".txt") ? name.substring(0, name.length() - 4) : name;
    }

    /**
     * Extracts a human-readable title from document text.
     * Scans the first 25 lines for a letter/email subject header
     * ({@code Re:}, {@code Subject:}, {@code Ref:}); falls back to the first
     * non-empty line; falls back to the document id.
     */
    static String extractTitle(String text, String docId) {
        List<String> lines = text.lines().limit(25).toList();
        for (String line : lines) {
            String s     = line.strip();
            String lower = s.toLowerCase();
            int colon    = s.indexOf(':');
            if (colon > 0) {
                String keyword = lower.substring(0, colon).strip();
                if (keyword.equals("re") || keyword.equals("subject") || keyword.equals("ref")) {
                    String value = s.substring(colon + 1).strip();
                    if (!value.isEmpty()) return value;
                }
            }
        }
        for (String line : lines) {
            String s = line.strip();
            if (!s.isEmpty()) return s;
        }
        return docId;
    }
}
