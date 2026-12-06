/**
 * Read-only control driven entirely by the catalog field type and options.
 * No field id string appears here; the caller passes the CatalogField record.
 */
import type { CatalogField, JsonValue } from '../api/types';
import styles from './FieldControl.module.css';

interface Props {
  field: CatalogField;
  value: JsonValue;
}

/**
 * Formats an ISO 8601 date string as an unambiguous human-readable date,
 * e.g. "2 Mar 2026".  Uses a fixed locale and month-name format so the
 * result is never ambiguous between MM/DD and DD/MM conventions.
 * Exported so it can be unit-tested independently.
 */
export function formatDate(iso: string): string {
  if (!iso) return '';
  try {
    const parts = iso.split('-').map(Number);
    const [y, m, d] = parts;
    if (!y || !m || !d) return iso;
    // Local date constructor avoids UTC-offset day shifts
    return new Intl.DateTimeFormat('en-GB', {
      day: 'numeric',
      month: 'short',
      year: 'numeric',
    }).format(new Date(y, m - 1, d));
  } catch {
    return iso;
  }
}

export function FieldControl({ field, value }: Props) {
  switch (field.type) {
    case 'coded': {
      const label = field.options?.find(o => o.code === String(value))?.label ?? String(value);
      return (
        <select
          className={styles.select}
          disabled
          value={String(value)}
          aria-label={field.label}
          onChange={() => { /* read-only */ }}
        >
          <option value={String(value)}>{label}</option>
        </select>
      );
    }

    case 'coded_multi': {
      const vals = Array.isArray(value) ? value.map(String) : [];
      if (vals.length === 0) return <span className={styles.empty}>none</span>;
      return (
        <div className={styles.chipList} role="list" aria-label={field.label}>
          {vals.map(v => {
            const label = field.options?.find(o => o.code === v)?.label ?? v;
            return (
              <span key={v} role="listitem" className={styles.chip}>{label}</span>
            );
          })}
        </div>
      );
    }

    case 'string_list': {
      const vals = Array.isArray(value) ? value.map(String) : [];
      if (vals.length === 0) return <span className={styles.empty}>none</span>;
      return (
        <div className={styles.chipList} role="list" aria-label={field.label}>
          {vals.map((v, i) => (
            <span key={`${v}-${i}`} role="listitem" className={styles.chip}>{v}</span>
          ))}
        </div>
      );
    }

    case 'date': {
      const isoVal = typeof value === 'string' ? value : '';
      const display = formatDate(isoVal);
      if (!isoVal) return <span className={styles.empty}>(no date)</span>;
      return (
        // Both the native date input (ISO value, accessible to screen readers and
        // keyboard users) and the unambiguous formatted label are always visible.
        <div className={styles.dateWrapper}>
          <input
            type="date"
            readOnly
            value={isoVal}
            aria-label={field.label}
            className={styles.readOnly}
          />
          {display && (
            <span className={styles.dateDisplay} aria-hidden="true">{display}</span>
          )}
        </div>
      );
    }

    case 'integer':
    case 'number':
      return (
        <input
          type="number"
          readOnly
          value={typeof value === 'number' ? value : ''}
          min={field.validation?.min ?? undefined}
          max={field.validation?.max ?? undefined}
          aria-label={field.label}
          className={styles.readOnly}
        />
      );

    case 'string':
    default: {
      const str = typeof value === 'string' ? value : String(value);
      return str === '' ? (
        <span className={styles.empty}>(empty)</span>
      ) : (
        <input
          type="text"
          readOnly
          value={str}
          aria-label={field.label}
          className={styles.readOnly}
        />
      );
    }
  }
}
