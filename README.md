# Case Intake Exercise

A pharmacovigilance case-intake pipeline that extracts structured adverse drug reaction data from free-text medical reports using a large language model, combined with a React review UI that lets a human reviewer read the source document and inspect every extracted field side by side.

The pipeline is catalog-driven: `catalog/field_catalog.json` is the single source of truth for field IDs, types, allowed values, and validation rules. No field identifier appears in Java or TypeScript source — both layers read it at runtime.

---

## Requirements

| Tool | Minimum version | Notes |
|------|----------------|-------|
| Java | 21 | The Maven wrapper (`backend/mvnw`) downloads Maven 3.10.2 automatically |
| Node.js | 20 | Used only for the frontend |
| Python | 3.11 (optional) | Required only to run `tools/check.py` or `scripts/score.sh` |

---

## Quick start

```bash
bash start.sh
```

This single command:
1. Checks for Java 21.
2. Builds the backend fat jar if `backend/target/` has no `*-exec.jar` (takes ~30 s the first time).
3. Starts the Spring API on **http://localhost:8080**, serving the committed `out/`, `documents/`, and `catalog/` — no API key required.
4. Installs `frontend/node_modules` if missing.
5. Launches the Vite dev server on **http://localhost:5173**.
6. Ctrl-C stops both processes cleanly.

```bash
bash start.sh --api-only   # skip the Vite dev server
```

> **Note on Git Bash / Windows**: if the script is ever `source`d by mistake it prints a warning. Always invoke it as `bash start.sh` or `./start.sh`.

---

## Running the tests

### Backend (Java / Spring Boot)

```bash
cd backend
./mvnw test
```

164 tests across catalog loading, LLM abstraction (Gemini + recording/replay), prompt building, quote location, field validation, case assembly, output writing, pipeline retry/throttle logic, and the REST API.

### Frontend (React / TypeScript)

```bash
cd frontend
npm test
```

73 tests (Vitest + React Testing Library) covering highlight segmentation, component rendering, all UI states (loading, error, empty, no-cases), field-row interactions, and the date formatter.

### TypeScript strict check

```bash
cd frontend
npx tsc --noEmit
```

`npx` resolves to the TypeScript binary installed in `frontend/node_modules`, so this must be run from inside `frontend/`.

---

## Rebuilding outputs from fixtures

```bash
bash replay.sh
```

Replays the saved LLM fixtures in `fixtures/` against the current catalog and assembler, then writes freshly generated case JSON to `out/`. No API key is needed; no network calls are made.

```bash
bash replay.sh path/to/alternate-catalog.json   # optional: use a different catalog
```

The script builds the jar first if necessary (quiet, stderr only), then prints a summary like:

```
[OK]   D01 (0.1s)
[OK]   D02 (0.0s)
...
Succeeded: 8   Skipped: 0   Failed: 0
```

Exit code 0 means all documents produced at least one case (or a valid empty-case document). Exit code 1 means at least one document failed hard.

> To verify outputs after a replay, run:
> ```bash
> python tools/check.py \
>   --catalog catalog/field_catalog.json \
>   --answers answers \
>   --out out \
>   --docs documents
> ```
> or the convenience wrapper `bash scripts/score.sh`.

---

## Running the pipeline live

Set the API key in your environment (never in source or committed files):

```bash
export LLM_API_KEY=your-gemini-api-key
```

Then run from the `backend/` directory:

```bash
cd backend
./mvnw spring-boot:run \
  -Dspring-boot.run.arguments="pipeline --mode=live"
```

The pipeline reads documents from `../documents/`, writes fixtures to `../fixtures/` (for future replay), and writes output JSON to `../out/`.

**Common options** (all go inside the `spring-boot.run.arguments` string):

| Option | Effect |
|--------|--------|
| `--only D01,D03` | Process only the named documents |
| `--force` | Overwrite existing `out/` and `fixtures/` files; without it, documents with both files are skipped |
| `--mode=replay` | Use recorded fixtures instead of calling the API |
| `--out=path/to/out` | Write results to a custom directory |

Example — re-run a single document, overwriting existing results:

```bash
./mvnw spring-boot:run \
  -Dspring-boot.run.arguments="pipeline --mode=live --only D04 --force"
```

---

## LLM provider and model

| Setting | Value |
|---------|-------|
| Provider | Google AI (Gemini) |
| Model alias | `gemini-flash-latest` |
| Model at time of runs | `google/gemini-3.8-flash` |
| Thinking level | `LOW` (default; overridable with `-Dllm.thinking-level=MINIMAL\|MEDIUM\|HIGH`) |
| Requests per minute cap | 60 |
| Max output tokens | 16 000 |
| API key header | `x-goog-api-key` (never in the URL) |

The model identifier is resolved at request time, so `gemini-flash-latest` automatically points to the current flash model in the Gemini v1beta API.

---

## Repository layout

```
case-intake-exercise/
│
├── catalog/
│   └── field_catalog.json        # Single source of truth for all field metadata
│
├── documents/                    # Source reports (D01.txt … D08.txt + PDFs)
├── fixtures/                     # Saved LLM responses keyed by docId/purpose
│   └── D01/
│       ├── extract.json          # Recorded extract request + response
│       └── repair.json           # Recorded repair pass (when used)
│
├── out/                          # Pipeline output — one JSON per document
│   └── D01.json
│
├── answers/                      # Reference answers for scoring
├── tools/
│   └── check.py                  # Official checker (provenance grounding, field scores)
├── scripts/
│   ├── score.sh                  # Convenience wrapper around check.py
│   ├── compare-out.py            # Diff two out/ directories
│   └── check-secrets.sh          # Git pre-commit hook — rejects committed keys
│
├── backend/                      # Spring Boot 3.5.16 / Java 21 pipeline + API
│   ├── mvnw                      # Maven 3.10.2 wrapper (downloads Maven on first run)
│   ├── pom.xml
│   └── src/main/java/com/casintake/
│       ├── catalog/              # CatalogLoader, CatalogField, FieldType …
│       ├── llm/                  # LanguageModel interface, GeminiLanguageModel,
│       │                         #   RetryingLanguageModel, RecordingLanguageModel,
│       │                         #   ReplayLanguageModel
│       ├── pipeline/             # PromptBuilder, ResponseSchemaBuilder,
│       │                         #   ResponseParser, QuoteLocator, FieldValidator,
│       │                         #   CaseAssembler, OutputWriter, Pipeline
│       └── api/                  # REST controllers, DTOs, GlobalExceptionHandler
│
├── frontend/                     # React 19 / TypeScript / Vite review UI
│   ├── src/
│   │   ├── api/                  # types.ts, client.ts
│   │   ├── components/           # TopBar, DocumentPane, FieldsPane, FieldRow …
│   │   ├── hooks/useApi.ts
│   │   └── utils/highlights.ts   # Code-point-safe text segmentation
│   └── vite.config.ts            # Dev proxy: /api → localhost:8080
│
├── start.sh                      # One-command dev stack (API + Vite)
├── replay.sh                     # Rebuild out/ from fixtures, no key needed
└── docs/
    └── DECISIONS.md              # Architecture and design decisions log
```

---

## How the catalog drives the pipeline and UI

`catalog/field_catalog.json` defines every field the pipeline must extract and the UI must display. Neither the Java pipeline nor the React frontend hard-codes any field identifier.

**Pipeline side**

1. `CatalogLoader` reads the JSON at startup and produces a `FieldCatalog` bean.
2. `PromptBuilder` generates the system prompt (field definitions, guidance) from the catalog.
3. `ResponseSchemaBuilder` generates the JSON schema for the model response from the catalog.
4. `FieldValidator` validates extracted values against the catalog's `type`, `options`, `pattern`, `min`, and `max` constraints.
5. `OutputWriter` serialises fields in catalog definition order.

**UI side**

1. The React app fetches `GET /api/catalog` on startup.
2. `FieldsPane` groups fields by the catalog's `sections` array in catalog order.
3. `FieldControl` picks the HTML control from the field's `type`:

| Catalog type | Control |
|---|---|
| `coded` | `<select>` showing catalog option labels |
| `coded_multi` | Chip list with catalog option labels |
| `date` | `<input type="date">` + formatted date label ("2 Mar 2026") |
| `integer` / `number` | `<input type="number">` respecting `min` / `max` |
| `string` | `<input type="text">` |
| `string_list` | Chip list |

Adding a new field to `field_catalog.json` automatically propagates to the prompt, schema, validator, and review UI without touching any source file.

---

## REST API

The Spring API starts on port 8080. The Vite dev proxy forwards all `/api/**` requests to it, so the browser only ever talks to port 5173 during development.

### `GET /api/catalog`

Returns the full catalog: sections, fields, options, validation constraints, confidence levels, and an `offsetNote` explaining that provenance offsets count Unicode code points (not UTF-16 string indexes).

```json
{
  "catalogVersion": "1.0",
  "confidenceLevels": ["high", "medium", "low"],
  "sections": [{"id": "patient", "label": "Patient"}, ...],
  "fields": [
    {
      "id": "suspect_drug_dose_unit",
      "label": "Dose unit",
      "section": "drug",
      "type": "coded",
      "options": [{"code": "mg", "label": "mg"}, ...],
      "validation": null,
      "guidance": "..."
    },
    ...
  ],
  "offsetNote": "Provenance start/end offsets count Unicode code points …"
}
```

### `GET /api/documents`

Returns a summary list of all `.txt` files in the documents directory, joined with any available extraction output.

```json
[
  {"id": "D01", "title": "Adverse reaction report – amoxicillin", "caseCount": 1, "flags": []},
  {"id": "D06", "title": "Product quality complaint", "caseCount": 0,
   "flags": ["no_patient", "no_adverse_event", "product_quality_complaint_only"]},
  ...
]
```

A `caseCount` of 0 and a `flags` entry of `"no_output_file"` means the document has not been processed yet.

### `GET /api/documents/{id}`

Returns the raw document text and the full pipeline output for a single document.

```json
{
  "id": "D01",
  "text": "Leeds, United Kingdom\n\nDate: 10 March 2026\n...",
  "offsetNote": "...",
  "extraction": {
    "document_id": "D01",
    "catalog_version": "1.0",
    "model": "google/gemini-3.8-flash",
    "flags": [],
    "cases": [
      {
        "case_index": 0,
        "label": "Mrs M.K.",
        "fields": {
          "patient_initials": {
            "status": "extracted",
            "value": "MK",
            "confidence": "high",
            "provenance": [{"quote": "Mrs M.K", "start": 276, "end": 283}]
          },
          ...
        }
      }
    ]
  }
}
```

`extraction` is `null` when no output file exists for the document.  
Document IDs must match `^[A-Za-z][A-Za-z0-9]{0,31}$`; requests with path traversal patterns (e.g. `../x`) are rejected with 400.
