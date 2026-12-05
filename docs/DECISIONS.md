# Decisions log (feeds NOTES.md and your interview answers)
Format: Date | Decision | Alternatives | Why | Trade-off

1. Quotes from model, positions computed in code | trust model offsets | LLMs miscount characters; provenance is 15 points | need a tolerant matcher (case/whitespace)
2. Fixtures keyed by docId + purpose, not prompt hash | hash of prompt | replay must survive catalog change | less strict matching
3. (add yours)
