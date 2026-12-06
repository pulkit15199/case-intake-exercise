package com.casintake.api;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

/**
 * {@code GET /api/documents} and {@code GET /api/documents/{id}}.
 * The id is validated against a strict allowlist pattern before any filesystem
 * access, preventing path-traversal attacks.
 */
@RestController
@RequestMapping("/api/documents")
public class DocumentController {

    /**
     * Allowed document id: starts with a letter, contains only letters and digits,
     * maximum 32 characters.  Rejects {@code .}, {@code /}, {@code \}, spaces,
     * {@code ..}, and other unsafe sequences.
     */
    static final Pattern VALID_ID = Pattern.compile("^[A-Za-z][A-Za-z0-9]{0,31}$");

    @Autowired DocumentService service;

    @GetMapping
    public List<DocumentSummary> listDocuments() throws IOException {
        return service.listDocuments();
    }

    @GetMapping("/{id}")
    public DocumentDetail getDocument(@PathVariable String id) throws IOException {
        if (!VALID_ID.matcher(id).matches()) {
            throw new InvalidDocumentIdException(
                    "'" + id + "' is not a valid document id (letters and digits only, "
                    + "max 32 chars, must start with a letter)");
        }
        return service.getDocument(id);
    }
}
