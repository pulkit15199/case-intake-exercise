package com.casintake;

import com.casintake.catalog.CatalogLoader;
import com.casintake.catalog.FieldCatalog;
import com.casintake.llm.GeminiLanguageModel;
import com.casintake.llm.LanguageModel;
import com.casintake.llm.RecordingLanguageModel;
import com.casintake.llm.ReplayLanguageModel;
import com.casintake.llm.RetryingLanguageModel;
import com.casintake.pipeline.Pipeline;
import com.casintake.pipeline.PipelineProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.stereotype.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.Set;

/**
 * Spring {@link ApplicationRunner} that activates when the first non-option argument is
 * {@code pipeline}.  When that argument is absent the application starts normally as an
 * HTTP server and this component does nothing.
 *
 * <p>Implements {@link ExitCodeGenerator} so that
 * {@code SpringApplication.exit(ctx)} in {@link CaseIntakeApplication#main} returns
 * exit code 0 when every document succeeded, or 1 when any failed.
 *
 * <p>Replay mode always overwrites existing outputs; skip-if-exists only applies to
 * live mode (and can be overridden with {@code --force}).
 */
@Component
public class CaseIntakePipelineRunner implements ApplicationRunner, ExitCodeGenerator {

    @Autowired ObjectMapper        mapper;
    @Autowired PipelineProperties  props;

    @Value("${llm.base-url:https://generativelanguage.googleapis.com/v1beta}")
    private String llmBaseUrl;

    @Value("${llm.model:gemini-flash-latest}")
    private String llmModel;

    @Value("${llm.requests-per-minute:60}")
    private int llmRpm;

    @Value("${llm.max-output-tokens:8192}")
    private int llmMaxOutputTokens;

    /** {@code null} when the property is unset, meaning {@code thinkingConfig} is omitted. */
    @Value("${llm.thinking-budget:#{null}}")
    private Integer llmThinkingBudget;

    /** Optional thinking level (MINIMAL, LOW, MEDIUM, HIGH, XHIGH — Gemini 3+ only). */
    @Value("${llm.thinking-level:#{null}}")
    private String llmThinkingLevel;

    private volatile int exitCode = 0;

    @Override
    public int getExitCode() { return exitCode; }

    @Override
    public void run(ApplicationArguments args) throws Exception {
        if (!args.getNonOptionArgs().contains("pipeline")) return;

        Path catalogPath = Path.of(opt(args, "catalog",   props.getCatalog()));
        Path docsDir     = Path.of(opt(args, "documents", props.getDocuments()));
        Path fixturesDir = Path.of(opt(args, "fixtures",  props.getFixtures()));
        Path outDir      = Path.of(opt(args, "out",       props.getOut()));
        String mode      =         opt(args, "mode",      props.getMode());
        boolean force    = args.containsOption("force");
        boolean isReplay = "replay".equalsIgnoreCase(mode);
        Set<String> only = parseOnly(args);

        // Replay always overwrites; live mode respects --force
        boolean effectiveForce = force || isReplay;

        FieldCatalog catalog = new CatalogLoader(mapper).load(catalogPath);
        LanguageModel model  = buildChain(mode, fixturesDir);

        List<Path> docs;
        try (var stream = Files.list(docsDir)) {
            docs = stream
                    .filter(p -> p.getFileName().toString().endsWith(".txt"))
                    .sorted()
                    .toList();
        }

        Pipeline.PipelineSummary summary = new Pipeline(model, catalog, outDir, fixturesDir, mapper)
                .run(docs, only, effectiveForce, System.out);
        summary.print(System.out);

        if (!summary.failed().isEmpty()) {
            exitCode = 1;
        }
    }

    // ── model chain ───────────────────────────────────────────────────────────

    private LanguageModel buildChain(String mode, Path fixturesDir) {
        if ("replay".equalsIgnoreCase(mode)) {
            return new ReplayLanguageModel(fixturesDir, mapper);
        }
        String apiKey = System.getenv("LLM_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException(
                    "LLM_API_KEY environment variable is not set. "
                    + "Set it before running in live mode.");
        }
        GeminiLanguageModel gemini = new GeminiLanguageModel(
                llmBaseUrl, llmModel, llmRpm, apiKey, mapper,
                llmMaxOutputTokens, llmThinkingBudget, llmThinkingLevel);
        RetryingLanguageModel retrying = new RetryingLanguageModel(
                gemini, props.getMaxAttempts(), llmRpm,
                Clock.systemUTC(),
                d -> { try { Thread.sleep(d.toMillis()); }
                       catch (InterruptedException e) { Thread.currentThread().interrupt(); } });
        return new RecordingLanguageModel(retrying, fixturesDir, mapper);
    }

    // ── argument helpers ──────────────────────────────────────────────────────

    private static String opt(ApplicationArguments args, String name, String defaultValue) {
        List<String> vals = args.getOptionValues(name);
        return (vals != null && !vals.isEmpty()) ? vals.get(0) : defaultValue;
    }

    private static Set<String> parseOnly(ApplicationArguments args) {
        List<String> vals = args.getOptionValues("only");
        if (vals == null || vals.isEmpty()) return Set.of();
        return Set.copyOf(List.of(vals.get(0).split(",")));
    }
}
