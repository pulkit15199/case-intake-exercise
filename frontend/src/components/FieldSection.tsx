import type { CatalogField, CaseData } from '../api/types';
import { FieldRow } from './FieldRow';
import styles from './FieldSection.module.css';

interface Props {
  sectionLabel: string;
  catalogFields: CatalogField[];
  caseData: CaseData;
  selectedFieldId: string | null;
  onSelectField: (id: string) => void;
  /** When true, fields needing attention sort to top within the section. */
  attentionFirst: boolean;
}

function needsAttention(field: ReturnType<typeof getCaseField>): boolean {
  if (!field) return false;
  if (field.status === 'conflict' || field.status === 'unknown') return true;
  if (field.status === 'extracted' &&
      (field.confidence === 'low' || field.confidence === 'medium')) return true;
  return false;
}

function attentionOrder(field: ReturnType<typeof getCaseField>): number {
  if (!field) return 1;
  if (field.status === 'conflict')   return 0;
  if (field.status === 'unknown')    return 1;
  if (field.status === 'extracted') {
    if (field.confidence === 'low')    return 2;
    if (field.confidence === 'medium') return 3;
  }
  return 4;
}

function getCaseField(caseData: CaseData, fieldId: string) {
  return caseData.fields[fieldId] ?? null;
}

export function FieldSection({
  sectionLabel,
  catalogFields,
  caseData,
  selectedFieldId,
  onSelectField,
  attentionFirst,
}: Props) {
  const sorted = attentionFirst
    ? [...catalogFields].sort((a, b) => {
        const fa = getCaseField(caseData, a.id);
        const fb = getCaseField(caseData, b.id);
        const diff = attentionOrder(fa) - attentionOrder(fb);
        if (diff !== 0) return diff;
        // Preserve original catalog order within same attention tier
        return catalogFields.indexOf(a) - catalogFields.indexOf(b);
      })
    : catalogFields;

  return (
    <section className={styles.section}>
      <h3 className={styles.heading}>{sectionLabel}</h3>
      <div className={styles.rows}>
        {sorted.map(cf => {
          const field = getCaseField(caseData, cf.id);
          if (!field) return null;
          return (
            <FieldRow
              key={cf.id}
              catalogField={cf}
              field={field}
              isSelected={selectedFieldId === cf.id}
              isAttention={needsAttention(field)}
              onSelect={() => onSelectField(cf.id)}
            />
          );
        })}
      </div>
    </section>
  );
}

export { needsAttention };
