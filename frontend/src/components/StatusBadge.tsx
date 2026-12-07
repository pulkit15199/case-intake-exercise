import type { FieldStatus } from '../api/types';
import { IconCheck, IconDash, IconWarning } from './Icons';
import styles from './StatusBadge.module.css';

interface Props {
  status: FieldStatus;
}

const CONFIG: Record<FieldStatus, { label: string; className: string }> = {
  extracted: { label: 'Extracted', className: styles.extracted },
  unknown:   { label: 'Unknown',   className: styles.unknown   },
  conflict:  { label: 'Conflict',  className: styles.conflict  },
};

export function StatusBadge({ status }: Props) {
  const { label, className } = CONFIG[status];
  return (
    <span className={`${styles.badge} ${className}`}>
      <span className={styles.icon}>
        {status === 'extracted' && <IconCheck />}
        {status === 'unknown'   && <IconDash />}
        {status === 'conflict'  && <IconWarning />}
      </span>
      <span>{label}</span>
    </span>
  );
}
