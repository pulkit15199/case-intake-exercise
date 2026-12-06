import type { CaseData } from '../api/types';
import styles from './CaseSwitcher.module.css';

interface Props {
  cases: CaseData[];
  activeIndex: number;
  onChange: (index: number) => void;
}

export function CaseSwitcher({ cases, activeIndex, onChange }: Props) {
  if (cases.length <= 1) return null;
  return (
    <div role="tablist" aria-label="Cases" className={styles.tabList}>
      {cases.map((c, i) => (
        <button
          key={c.case_index}
          role="tab"
          aria-selected={i === activeIndex}
          className={styles.tab}
          onClick={() => onChange(i)}
          type="button"
        >
          {c.label}
        </button>
      ))}
    </div>
  );
}
