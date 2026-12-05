package com.casintake.llm;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * A {@link LanguageModel} decorator that calls a delegate and persists each exchange as
 * a {@link Fixture} JSON file under {@code <fixturesBase>/<documentId>/<purpose>.json}.
 *
 * <p>The fixture contains only the {@link ModelRequest} fields and the {@link ModelResponse}.
 * HTTP headers (including the API key) are never part of {@code ModelRequest} and therefore
 * cannot appear in a fixture file.
 *
 * <p>The fixture content is fully deterministic: all fields are plain strings or an enum,
 * so there are no timestamps, random nonces, or session identifiers that would make
 * successive writes differ or produce noisy diffs.
 *
 * <p>Writing is done atomically: the JSON is first written to a {@code .tmp} file in the
 * same directory as the destination, then renamed into place.  A reader therefore always
 * sees either the previous complete fixture or the new complete fixture, never a partial
 * write.
 */
public class RecordingLanguageModel implements LanguageModel {

    private final LanguageModel delegate;
    private final Path fixturesBase;
    private final ObjectMapper mapper;

    public RecordingLanguageModel(LanguageModel delegate, Path fixturesBase, ObjectMapper mapper) {
        this.delegate = delegate;
        this.fixturesBase = fixturesBase;
        this.mapper = mapper;
    }

    @Override
    public ModelResponse complete(ModelRequest request) {
        ModelResponse response = delegate.complete(request);
        writeFixture(request, response);
        return response;
    }

    private void writeFixture(ModelRequest request, ModelResponse response) {
        Path dest = fixturePath(request);
        Path dir  = dest.getParent();
        try {
            Files.createDirectories(dir);
            // Write to a temp file in the same directory so the final rename stays
            // on the same filesystem and cannot leave a partially-written destination.
            Path tmp = Files.createTempFile(dir, ".fixture-", ".tmp");
            try {
                mapper.writerWithDefaultPrettyPrinter()
                      .writeValue(tmp.toFile(), new Fixture(request, response));
                Files.move(tmp, dest, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException | RuntimeException e) {
                try { Files.deleteIfExists(tmp); } catch (IOException ignored) {}
                throw e;
            }
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to write fixture to " + dest, e);
        }
    }

    Path fixturePath(ModelRequest request) {
        return fixturesBase
                .resolve(request.documentId())
                .resolve(request.purpose().name().toLowerCase() + ".json");
    }
}
