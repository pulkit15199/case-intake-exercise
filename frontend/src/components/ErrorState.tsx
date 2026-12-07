import { IconRefresh } from './Icons';
import styles from './ErrorState.module.css';

interface Props {
  label: string;
  message: string;
  onRetry: () => void;
}

export function ErrorState({ label, message, onRetry }: Props) {
  return (
    <div className={styles.container} role="alert">
      <p className={styles.title}>Could not load {label}</p>
      <p className={styles.message}>{message}</p>
      <button className={styles.retryBtn} onClick={onRetry} type="button">
        <IconRefresh />
        Retry
      </button>
    </div>
  );
}
