---
inclusion: always
---
# Repository layout
```
backend/                 Spring Boot (pipeline + API)
  src/main/java/.../catalog/     Catalog model + loader
  src/main/java/.../llm/         LanguageModel, Gemini, Recording, Replay, throttling/retry
  src/main/java/.../pipeline/    PromptBuilder, ResponseParser, QuoteLocator, Validator, CaseAssembler, Runner
  src/main/java/.../api/         Controllers + services reading out/
  src/test/java/...              Offline tests
frontend/                Vite + React 19 + TS
  src/api/ src/components/ src/features/review/ src/lib/
catalog/ schema/ answers/ tools/ documents/   (from the exercise zip, unchanged)
fixtures/                recorded model exchanges (committed, no key)
out/                     pipeline outputs (committed)
replay.sh                rebuilds out/ from fixtures, no key/network. Optional arg: catalog path
docs/                    DECISIONS.md, INTERVIEW-PREP.md, brief/
NOTES.md  README.md
```
Keep classes small and single-purpose. Name by role (`QuoteLocator`, not `Helper`).
