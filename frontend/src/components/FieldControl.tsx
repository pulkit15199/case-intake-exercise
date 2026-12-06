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

    case 'date':
      return (
        <input
          type="date"
          readOnly
          value={typeof value === 'string' ? value : ''}
          aria-label={field.label}
          className={styles.readOnly}
        />
      );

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
