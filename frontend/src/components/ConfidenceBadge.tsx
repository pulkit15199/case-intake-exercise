import type { ConfidenceLevel } from '../api/types';
import { IconCircleFull, IconCircleHalf, IconCircleEmpty } from './Icons';
import styles from './ConfidenceBadge.module.css';

interface Props {
  confidence: ConfidenceLevel;
}

const CONFIG: Record<ConfidenceLevel, { label: string; className: string }> = {
  high:   { label: 'High',   className: styles.high   },
  medium: { label: 'Medium', className: styles.medium },
  low:    { label: 'Low',    className: styles.low    },
};

export function ConfidenceBadge({ confidence }: Props) {
  const { label, className } = CONFIG[confidence];
  return (
    <span className={`${styles.badge} ${className}`}>
      <span className={styles.icon}>
        {confidence === 'high'   && <IconCircleFull />}
        {confidence === 'medium' && <IconCircleHalf />}
        {confidence === 'low'    && <IconCircleEmpty />}
      </span>
      <span>{label}</span>
    </span>
  );
}
