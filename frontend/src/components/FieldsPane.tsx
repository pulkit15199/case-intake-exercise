import { useState, useRef, useEffect } from 'react';
import type { CatalogResponse, ExtractionOutput } from '../api/types';
import type { Highlight } from '../utils/highlights';
import { CaseSwitcher } from './CaseSwitcher';
import { FieldSection, needsAttention } from './FieldSection';
import { NoCasesState } from './NoCasesState';
import styles from './FieldsPane.module.css';

interface Props {
  catalog: CatalogResponse;
  extraction: ExtractionOutput | null;
  /** Currently selected field id — controlled by the parent (App). */
  selectedFieldId: string | null;
  /** Called when any field is selected (row click, Jump button, or external). */
  onSelectField: (fieldId: string) => void;
  /** Called with updated highlights whenever the selection or case changes. */
  onHighlightsChange: (highlights: Highlight[], animKey: number) => void;
}

export function FieldsPane({
  catalog,
  extraction,
  selectedFieldId,
  onSelectField,
  onHighlightsChange,
}: Props) {
  const [activeCaseIndex, setActiveCaseIndex] = useState(0);
  const [attentionFirst, setAttentionFirst] = useState(false);
  const [scrollTrigger, setScrollTrigger] = useState(0);
  const scrollRef = useRef<HTMLDivElement>(null);
  /**
   * Monotonically-increasing animation key for the highlight pulse.
   * A ref avoids stale-closure issues inside useEffect while still letting us
   * pass the new value synchronously to onHighlightsChange.
   */
  const animKeyRef = useRef(0);

  // ── Sync highlights + scroll-to-row whenever the selection changes ──────────
  //
  // This single effect is the source of truth for highlight computation.
  // It fires whether the selection came from a field row click, a mark click
  // in the document pane, or keyboard navigation — the caller always goes
  // through App's selectedFieldId state.
  const casesRef = useRef(extraction?.cases ?? []);
  casesRef.current = extraction?.cases ?? [];
  const activeCaseIndexRef = useRef(activeCaseIndex);
  activeCaseIndexRef.current = activeCaseIndex;

  useEffect(() => {
    const cases = casesRef.current;
    const safeIdx = Math.min(activeCaseIndexRef.current, cases.length - 1);
    const activeCase = cases[safeIdx] ?? null;

    if (!selectedFieldId || !activeCase) {
      return;
    }

    const f = activeCase.fields[selectedFieldId];
    const newHighlights: Highlight[] =
      f?.status === 'extracted'
        ? f.provenance.map(p => ({
            start: p.start,
            end: p.end,
            // fieldId comes from catalog data (the key in the fields map), not a literal
            fieldId: selectedFieldId,
          }))
        : [];

    animKeyRef.current += 1;
    onHighlightsChange(newHighlights, animKeyRef.current);

    // Scroll the field row into view.  data-field-id is set by FieldRow.
    if (scrollRef.current) {
      // selectedFieldId is a runtime value from catalog data, never a literal
      const row = scrollRef.current.querySelector(`[data-field-id="${selectedFieldId}"]`);
      row?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
    }
  // selectedFieldId is the only intentional trigger; other values are
  // read through refs to avoid stale closures without re-running the effect.
  // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [selectedFieldId]);

  // ── Scroll to first attention field when the button is clicked ──────────────
  useEffect(() => {
    if (scrollTrigger === 0 || !scrollRef.current) return;
    const first = scrollRef.current.querySelector('[data-attention="true"]');
    first?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  }, [scrollTrigger]);

  // ── Early-return states ─────────────────────────────────────────────────────

  if (!extraction) {
    return (
      <section className={styles.pane} aria-label="Field extraction">
        <div className={styles.noExtraction}>
          <p>No extraction output yet for this document.</p>
          <p>Run the pipeline in live mode to generate it.</p>
        </div>
      </section>
    );
  }

  const cases = extraction.cases;

  if (cases.length === 0) {
    return (
      <section className={styles.pane} aria-label="Field extraction">
        <NoCasesState flags={extraction.flags} />
      </section>
    );
  }

  const safeIndex = Math.min(activeCaseIndex, cases.length - 1);
  const activeCase = cases[safeIndex];

  const attentionCount = catalog.fields.filter(cf => {
    const f = activeCase.fields[cf.id];
    return f ? needsAttention(f) : false;
  }).length;

  function handleSelectField(fieldId: string) {
    // Delegate upward; the useEffect above reacts to the resulting prop change.
    onSelectField(fieldId);
  }

  function handleCaseChange(index: number) {
    setActiveCaseIndex(index);
    onSelectField('');   // clear selection on case switch
    animKeyRef.current += 1;
    onHighlightsChange([], animKeyRef.current);
  }

  function handleAttentionClick() {
    setAttentionFirst(true);
    setScrollTrigger(t => t + 1);
  }

  const fieldsBySection = new Map<string, typeof catalog.fields>();
  for (const section of catalog.sections) {
    fieldsBySection.set(
      section.id,
      catalog.fields.filter(f => f.section === section.id),
    );
  }

  return (
    <section className={styles.pane} aria-label="Field extraction">
      <CaseSwitcher
        cases={cases}
        activeIndex={safeIndex}
        onChange={handleCaseChange}
      />

      <div className={styles.header}>
        {attentionCount === 0 ? (
          <span className={`${styles.attentionCount} ${styles.attentionOk}`}>
            All fields look good
          </span>
        ) : (
          <button
            type="button"
            className={styles.attentionBtn}
            onClick={handleAttentionClick}
            aria-label={`Show ${attentionCount} fields needing attention first`}
          >
            {attentionCount} field{attentionCount !== 1 ? 's' : ''} need attention
          </button>
        )}

        <label className={styles.toggleLabel}>
          <input
            type="checkbox"
            checked={attentionFirst}
            onChange={e => setAttentionFirst(e.target.checked)}
          />
          Needs attention first
        </label>
      </div>

      <div className={styles.scroll} ref={scrollRef}>
        {catalog.sections.map(section => {
          const sectionFields = fieldsBySection.get(section.id) ?? [];
          if (sectionFields.length === 0) return null;
          return (
            <FieldSection
              key={section.id}
              sectionLabel={section.label}
              catalogFields={sectionFields}
              caseData={activeCase}
              selectedFieldId={selectedFieldId}
              onSelectField={handleSelectField}
              attentionFirst={attentionFirst}
            />
          );
        })}
      </div>

      {extraction.model && (
        <footer className={styles.model}>
          Model: {extraction.model}
        </footer>
      )}
    </section>
  );
}
