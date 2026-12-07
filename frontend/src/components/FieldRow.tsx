import type { CatalogField, CaseField } from '../api/types';
import { StatusBadge } from './StatusBadge';
import { ConfidenceBadge } from './ConfidenceBadge';
import { FieldControl } from './FieldControl';
import styles from './FieldRow.module.css';

interface Props {
  catalogField: CatalogField;
  field: CaseField;
  isSelected: boolean;
  /** True when this field has a status or confidence that needs reviewer attention. */
  isAttention: boolean;
  onSelect: () => void;
}

export function FieldRow({ catalogField, field, isSelected, isAttention, onSelect }: Props) {
  const cls = [
    styles.row,
    isSelected            ? styles.rowSelected : '',
    field.status === 'unknown'  ? styles.rowUnknown  : '',
    field.status === 'conflict' ? styles.rowConflict : '',
  ].filter(Boolean).join(' ');

  return (
    <div
      className={cls}
      onClick={onSelect}
      onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onSelect(); } }}
      role="button"
      tabIndex={0}
      aria-pressed={isSelected}
      aria-label={`${catalogField.label}: ${field.status}`}
      data-attention={isAttention ? 'true' : undefined}
      data-field-id={catalogField.id}
    >
      {/* Top row: label + badges */}
      <div className={styles.top}>
        <span className={styles.label}>{catalogField.label}</span>
        <div className={styles.badges}>
          <StatusBadge status={field.status} />
          {field.status === 'extracted' && (
            <ConfidenceBadge confidence={field.confidence} />
          )}
        </div>
      </div>

      {/* Value control — only for extracted fields */}
      {field.status === 'extracted' && (
        <div className={styles.value}>
          <FieldControl field={catalogField} value={field.value} />
        </div>
      )}

      {/* Quote preview with Jump-to-source button */}
      {field.status === 'extracted' && field.provenance.length > 0 && (
        <div className={styles.quotePreview}>
          <span
            className={styles.quoteText}
            title={field.provenance.map(p => `"${p.quote}"`).join(' · ')}
          >
            {field.provenance.map((p, i) => (
              <span key={i}>
                {i > 0 && <span className={styles.quoteSep}> · </span>}
                &ldquo;{p.quote}&rdquo;
              </span>
            ))}
          </span>
          <button
            type="button"
            className={styles.jumpBtn}
            onClick={e => { e.stopPropagation(); onSelect(); }}
            aria-label={`Jump to source for ${catalogField.label}`}
          >
            ↩ Jump
          </button>
        </div>
      )}

      {/* Unknown placeholder */}
      {field.status === 'unknown' && (
        <span className={styles.unknownHint}>
          {field.note ?? 'Not stated in document'}
        </span>
      )}

      {/* Note — shown for conflict (required) and extracted (optional) */}
      {field.status === 'conflict' && field.note && (
        <p className={`${styles.note} ${styles.noteConflict}`}>{field.note}</p>
      )}
      {field.status === 'extracted' && field.note && (
        <p className={styles.note}>{field.note}</p>
      )}
    </div>
  );
}
