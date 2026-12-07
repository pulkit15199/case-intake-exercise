import type { DocumentSummary } from '../api/types';
import styles from './TopBar.module.css';

interface Props {
  documents: DocumentSummary[];
  selectedId: string | null;
  onSelect: (id: string) => void;
}

export function TopBar({ documents, selectedId, onSelect }: Props) {
  const selected = documents.find(d => d.id === selectedId) ?? null;

  return (
    <header className={styles.bar}>
      <span className={styles.appName}>Case Intake Review</span>
      <div className={styles.divider} role="separator" />
      <div className={styles.selectorGroup}>
        <label className={styles.selectorLabel} htmlFor="doc-select">
          Document
        </label>
        <select
          id="doc-select"
          className={styles.select}
          value={selectedId ?? ''}
          onChange={e => onSelect(e.target.value)}
          aria-label="Select document"
        >
          {documents.length === 0 && <option value="">No documents</option>}
          {documents.map(d => (
            <option key={d.id} value={d.id}>
              {d.id} — {d.title}
            </option>
          ))}
        </select>

        {selected && selected.caseCount > 0 && (
          <span className={styles.caseCount} aria-label={`${selected.caseCount} case${selected.caseCount !== 1 ? 's' : ''}`}>
            {selected.caseCount} case{selected.caseCount !== 1 ? 's' : ''}
          </span>
        )}

        {selected && selected.flags.length > 0 && (
          <div className={styles.flags} aria-label="Document flags">
            {selected.flags.map(flag => (
              <span key={flag} className={styles.flag}>{flag}</span>
            ))}
          </div>
        )}
      </div>
    </header>
  );
}
