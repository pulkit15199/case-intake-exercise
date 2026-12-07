import styles from './Skeleton.module.css';

type Width = 'short' | 'medium' | 'long' | 'full';

interface LineProps {
  width?: Width;
  style?: React.CSSProperties;
}

export function SkeletonLine({ width = 'full', style }: LineProps) {
  return <span className={`${styles.line} ${styles[width]}`} style={style} aria-hidden="true" />;
}

interface BlockProps {
  lines?: number;
  gap?: string;
}

/** A stack of skeleton lines for a loading placeholder. */
export function SkeletonBlock({ lines = 3, gap = '10px' }: BlockProps) {
  const widths: Width[] = ['long', 'medium', 'short', 'full', 'long', 'medium'];
  return (
    <div role="status" aria-label="Loading…" style={{ display: 'flex', flexDirection: 'column', gap }}>
      {Array.from({ length: lines }, (_, i) => (
        <SkeletonLine key={i} width={widths[i % widths.length]} />
      ))}
    </div>
  );
}
