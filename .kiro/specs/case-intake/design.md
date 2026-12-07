# System design

Flow: `documents/*.txt` + `catalog/field_catalog.json` → PromptBuilder → LanguageModel (live | recording | replay) → ResponseParser → QuoteLocator → FieldValidator → CaseAssembler → `out/<ID>.json` → REST API → React review UI.

Key components: CatalogLoader, PromptBuilder, ResponseSchemaBuilder, LanguageModel (+ GeminiLanguageModel, RecordingLanguageModel, ReplayLanguageModel, RetryingLanguageModel), ResponseParser, QuoteLocator, FieldValidator, CaseAssembler, OutputWriter, Pipeline, CaseIntakePipelineRunner, CatalogController, DocumentController.

Invariants:
- Every catalog field present in every case output
- `extracted` status requires value + confidence + at least one locatable quote
- No field id hardcoded in Java or TypeScript source
- No API key stored in the repository
- Replay is deterministic given the same fixtures and catalog
