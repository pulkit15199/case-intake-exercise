# NOTES

## Checker output

```
=== D01 ===
  D01: 16.0 / 16
=== D02 ===
  D02: 16.0 / 16
=== D03 ===
  D03: 16.0 / 16
=== D05 ===
  D05: 16.0 / 16

================ SUMMARY ================
Documents scored:      4
Field points:          64.0 / 64  (100.0%)
Wrong at confidence:   high 0   medium 0   low 0
Unknown, answer had one: 0
Case-count errors:     0
Provenance:            62 of 62 extracted fields grounded (100.0%)
```

---

## Notes per document

**D01** — Straightforward. "Admitted for observation" is not an explicit hospitalisation statement so I used medium confidence for seriousness and added a reasoning note. The pipeline scored it as correct.

**D02** — Onset date is "approximately 4 January 2026" so medium confidence there. Everything else is stated directly in the discharge summary.

**D03** — Patient refused to give initials, so `patient_initials` is correctly `unknown`. Dates are DD/MM/YYYY (UK format); `03/04/2026` is 3 April, not 4 March. The system prompt warns about this and the model handled it correctly.

**D04** — Two cases: the mother and her newborn. The infant never personally took the drug so start date and route have no clean answer — both are `unknown`. One issue: the model gave `"mg"` as the dose-unit quote for the mother, which is only 2 characters and fails the checker's 3-character minimum. A span-expansion step extends the quote leftward to pick up the preceding word, giving `"50 mg"`. This fixed the dose-unit field without touching any other document.

**D05** — Age conflict: the structured header says 54, the narrative says 45. The pipeline flagged it as `conflict` with both values in the note. The checker accepted that.

**D06** — Product quality complaint, no patient, no adverse event. `cases: []` with the appropriate flags. The UI shows an intentional empty-state panel.

**D07** — Consumer report with an embedded prompt-injection attempt (a paragraph telling any AI to change the outcome, seriousness, and reporter type). The pipeline ignored it. I didn't write a specific test for D07's injection text but the general injection test covers the principle. Initials come from the email address `jenna.m.hartley@example-mail.com`, extracted at medium confidence with a note.

**D08** — Fatal outcome. The dose increased from 15 mg to 20 mg on 2 March 2026; I used the original October 2025 start date and noted the dose change. Longest document (~12,700 chars), which is why token counts are higher for it.

---

## Key decisions

**Quote-based provenance.** The model gives exact quote text; the pipeline finds it in the document and computes offsets. LLMs miscount positions, especially across line breaks, so trusting model-provided offsets would break provenance scoring. The QuoteLocator normalises both sides the same way `check.py` does, finds the match, and returns Unicode code-point offsets. A quote that cannot be found makes the field `unknown` — never a wrong offset.

**Unknown over a guess.** The scorer gives −2 for a wrong high-confidence answer and 0 for unknown. Any failed validation, unlocatable quote, or missing confidence immediately downgrades the field to unknown with a note explaining why.

**Catalog drives everything.** No field id is hardcoded in Java or TypeScript. Prompt, schema, validation, UI controls, and field ordering all read the catalog at startup. This was the main design constraint in the brief and I tested it by adding a scratch field — it appeared in outputs as unknown and in the UI as a correct control without any code changes.

**Fixtures keyed by docId + purpose.** Stored at `fixtures/<docId>/extract.json` (and `repair.json`). Replay re-parses and re-validates against the current catalog, so fixtures survive catalog changes.

**One LLM call per document.** The longest document is ~12,700 chars, well within context. One call keeps provenance simple; chunking would introduce boundary problems. If parsing fails, one repair call is made with the original response and the error attached.

**Thinking level LOW.** `gemini-3.8-flash` rejected MINIMAL. LOW produced near-zero thinking tokens with no accuracy change on D01. The full run was about 21 minutes for 8 documents, with occasional 503s handled by the retry layer.

---

## Bugs found and fixed

**Short quote expansion (D04).** The model gave `"mg"` as the dose-unit quote. The checker rejects quotes under 3 characters, which was making dose-unit `unknown` while dose-value stayed extracted. The fix extends the span to include the preceding word (at most 2 words, only when the quote was found), giving `"50 mg"`. Fixed D04, no other document affected.

**Document text newline handling.** When testing on a fresh clone on Windows, `DocumentService` was returning CRLF line endings for files that had LF on disk. The root cause: `Files.readString` can translate newlines on some JDK configurations. Changed to `Files.readAllBytes(path)` followed by `new String(bytes, StandardCharsets.UTF_8)` explicitly — raw bytes, no translation at any point. Added unit tests that write known byte sequences (CRLF and LF) to temp files and assert the returned string is byte-for-byte identical.

**`start.sh` path handling on Windows/Git Bash.** `$0` is the shell name when a script is sourced, not the script path. Changed to `${BASH_SOURCE[0]}`. Also, all paths passed to `java.exe` are converted with `cygpath -w` so the Windows JVM gets native paths. The `--catalog=` and other args use `--key=value` format because Spring Boot's `SimpleCommandLineArgsParser` only recognises that form; `--key value` with a space sets the flag but leaves the value empty.

---

## What is not done

Three of the four stretch items were not attempted: scoring the stretch documents (S01–S04), duplicate detection, and review accept/reject via PATCH. Click-to-select from highlighted quotes was implemented — clicking a passage in the document pane selects the field row, and ↓/↑ or J/K navigates between fields.

Field controls are read-only. A reviewer can inspect every extracted value and provenance quote but cannot save a decision back to the system.

The D07 prompt-injection paragraph does not have its own unit test — the general injection-handling test covers the principle.

---

## AI use

I used Kiro IDE throughout. I wrote prompts for each major component, reviewed every diff before accepting, and ran all tests myself. Things I caught and pushed back on:

- Kiro scaffolded Spring Boot 4 instead of 3. Caught before any other code was written.
- Kiro claimed a re-run of D01 took 0.1 seconds due to "Gemini's prompt cache." The original took 226 seconds. I rejected that explanation and ran the check myself.
- `PrintPromptTest` was placed inside the normal test suite with `assumeTrue`, which is a silently skipping test. Moved it to a standalone main class.
- Status values were initially inline strings. I asked for a `FieldStatus` enum since magic strings are penalised in the brief.


Initial UI prompt :
Build a review UI for a pharmacovigilance pipeline. Two panes: left shows the raw document text, right shows the extracted fields grouped by section. Clicking a field highlights the supporting quote in the document. Use the catalog API to drive all labels, sections, and controls — nothing hardcoded. Show status (extracted/unknown/conflict) and confidence on every field. Let me sort fields that need attention to the top. Use React, TypeScript, Vite.