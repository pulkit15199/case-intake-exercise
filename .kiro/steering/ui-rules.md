---
inclusion: fileMatch
fileMatchPattern: "frontend/**/*.{ts,tsx,css}"
---
# UI rules
- All field order, labels, sections, controls come from `GET /api/catalog`. No field id string in UI source. Control by `type`: `coded` select, `coded_multi` multi-select, `date` date input, `integer/number` numeric input, `string` text, `string_list` tag/list input.
- Layout: left = document text with highlight; right = fields grouped by catalog section. Case switcher when `cases.length > 1`.
- Selecting a field highlights its quote(s) and scrolls them into view (use character offsets; render text in segments, not innerHTML injection).
- Status + confidence readable at a glance: use icon + text + colour (never colour alone, accessibility). `unknown` and `conflict` have distinct visual treatment. Provide a "show risky first" toggle (low confidence, conflict, unknown).
- States: loading skeleton, error with retry, empty document list, document with zero cases looks intentional (show flags and the reason).
- Design: clear hierarchy, consistent spacing scale, restrained palette, readable monospace-or-serif document pane, subtle motion (respect prefers-reduced-motion).
- TypeScript strict, no `any`. API types in one file. Components small. `npx tsc --noEmit` passes.
- Stretch (only after core): click highlight selects field; keyboard next/prev/accept/reject; accept/reject/edit via PATCH; duplicates side by side.
