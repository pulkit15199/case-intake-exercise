# Design seed (give this to Kiro spec mode, then refine)
Flow: documents/*.txt + catalog -> PromptBuilder -> LanguageModel (live | recording | replay) -> ResponseParser -> QuoteLocator -> Validator -> CaseAssembler -> out/<ID>.json -> API -> React review UI.

Components: CatalogLoader, PromptBuilder, ResponseSchemaBuilder, LanguageModel(+Gemini, Recording, Replay), RetryingThrottledClient, ResponseParser, QuoteLocator, FieldValidator, CaseAssembler, OutputWriter, PipelineRunner, DocumentRepository (reads out/), CatalogController, DocumentController.

Invariants: every catalog field present in every case; extracted => value+confidence+provenance>=1; no field id in code; no key in repo; replay deterministic.
