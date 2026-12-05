package com.casintake.llm;

import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * A {@link LanguageModel} that reads fixtures written by {@link RecordingLanguageModel}
 * and returns the recorded response without making any network call.
 *
 * <p>A missing fixture throws {@link IllegalStateException} immediately.  Silently falling
 * back to a live call would defeat the purpose of a deterministic offline replay.
 *
 * <p>Runner note: when the Runner runs in replay mode it should catch this exception per
 * document, flag that document as un-replayable, and continue with the remaining documents
 * rather than aborting the whole run.  That handling belongs in the Runner, not here.
 */
public class ReplayLanguageModel implements LanguageModel {

    private final Path fixturesBase;
    private final ObjectMapper mapper;

    public ReplayLanguageModel(Path fixturesBase, ObjectMapper mapper) {
        this.fixturesBase = fixturesBase;
        this.mapper = mapper;
    }

    @Override
    public ModelResponse complete(ModelRequest request) {
        Path file = fixturePath(request);
        if (!Files.exists(file)) {
            throw new IllegalStateException(
                    "No fixture for " + request.documentId() + "/" + request.purpose()
                    + ". Expected at " + file.toAbsolutePath().normalize()
                    + ". Run the pipeline in recording mode first.");
        }
        try {
            return mapper.readValue(file.toFile(), Fixture.class).response();
        } catch (IOException e) {
            throw new UncheckedIOException("Failed to read fixture from " + file, e);
        }
    }

    Path fixturePath(ModelRequest request) {
        return fixturesBase
                .resolve(request.documentId())
                .resolve(request.purpose().name().toLowerCase() + ".json");
    }
}
