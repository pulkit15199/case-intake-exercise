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
  onHighlightsChange: (highlights: Highlight[], animKey: number) => void;
}

export function FieldsPane({ catalog, extraction, onHighlightsChange }: Props) {
  const [activeCaseIndex, setActiveCaseIndex] = useState(0);
  const [selectedFieldId, setSelectedFieldId] = useState<string | null>(null);
  const [attentionFirst, setAttentionFirst] = useState(false);
  const [animKey, setAnimKey] = useState(0);
  /** Incremented by the attention button to trigger a scroll after re-render. */
  const [scrollTrigger, setScrollTrigger] = useState(0);
  const scrollRef = useRef<HTMLDivElement>(null);

  /** After attentionFirst is enabled by the button, scroll to the first flagged field. */
  useEffect(() => {
    if (scrollTrigger === 0 || !scrollRef.current) return;
    const first = scrollRef.current.querySelector('[data-attention="true"]');
    first?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  }, [scrollTrigger]);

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
    const f = activeCase.fields[fieldId];
    const highlights: Highlight[] =
      f?.status === 'extracted'
        ? f.provenance.map(p => ({ start: p.start, end: p.end }))
        : [];
    const nextKey = animKey + 1;
    setAnimKey(nextKey);
    setSelectedFieldId(fieldId);
    onHighlightsChange(highlights, nextKey);
  }

  function handleCaseChange(index: number) {
    setActiveCaseIndex(index);
    setSelectedFieldId(null);
    onHighlightsChange([], animKey);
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
