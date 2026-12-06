import { IconDocument } from './Icons';
import styles from './NoCasesState.module.css';

interface Props {
  flags: string[];
}

export function NoCasesState({ flags }: Props) {
  return (
    <div className={styles.container} role="status">
      <span className={styles.icon}><IconDocument /></span>
      <h2 className={styles.heading}>No reportable case found</h2>
      <p className={styles.description}>
        This document does not contain a reportable adverse drug reaction case.
        The source text is still visible in the left pane for reference.
      </p>
      {flags.length > 0 && (
        <div className={styles.flagsBlock}>
          <h3 className={styles.flagsHeading}>Document flags</h3>
          <ul className={styles.flagList}>
            {flags.map(flag => (
              <li key={flag}>
                <span className={styles.flag}>{flag}</span>
              </li>
            ))}
          </ul>
        </div>
      )}
    </div>
  );
}
