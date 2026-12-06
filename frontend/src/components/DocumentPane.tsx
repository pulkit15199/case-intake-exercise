import { useRef, useEffect, useCallback } from 'react';
import type { Highlight } from '../utils/highlights';
import { HighlightedText } from './HighlightedText';
import styles from './DocumentPane.module.css';

interface Props {
  docId: string;
  title: string;
  text: string;
  highlights: Highlight[];
  /** Incremented when the selection changes — drives the pulse animation. */
  animationKey: number;
}

export function DocumentPane({ docId, title, text, highlights, animationKey }: Props) {
  const firstMarkRef = useRef<HTMLElement | null>(null);

  // Scroll the first highlight into view when the selection changes
  useEffect(() => {
    firstMarkRef.current?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  }, [animationKey]);

  const handleFirstHighlight = useCallback((el: HTMLElement | null) => {
    firstMarkRef.current = el;
  }, []);

  return (
    <section className={styles.pane} aria-label="Source document">
      <div className={`${styles.inner} ${styles.fadeIn}`} key={docId}>
        <div className={styles.header}>
          <h2 className={styles.docTitle}>{title}</h2>
          <span className={styles.docId}>{docId}</span>
        </div>
        <article className={styles.textBody}>
          <HighlightedText
            text={text}
            highlights={highlights}
            onFirstHighlight={handleFirstHighlight}
            animationKey={animationKey}
          />
        </article>
      </div>
    </section>
  );
}
