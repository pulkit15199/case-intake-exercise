import { useCallback } from 'react';
import { buildSegments, type Highlight } from '../utils/highlights';
import styles from './HighlightedText.module.css';

interface Props {
  text: string;
  highlights: Highlight[];
  /**
   * Called with the first highlighted <mark> element so the parent can
   * scroll it into view.  Called with null when there are no highlights.
   */
  onFirstHighlight?: (el: HTMLElement | null) => void;
  /** Incremented by the parent to replay the pulse animation. */
  animationKey?: number;
}

export function HighlightedText({ text, highlights, onFirstHighlight, animationKey = 0 }: Props) {
  const segments = buildSegments(text, highlights);
  let firstSeen = false;

  const firstMarkRef = useCallback(
    (el: HTMLElement | null) => { onFirstHighlight?.(el); },
    // animationKey forces a new callback reference when highlights change, so
    // the new <mark> element re-triggers the pulse animation via remount.
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [onFirstHighlight, animationKey],
  );

  return (
    <span className={styles.root}>
      {segments.map(seg => {
        if (!seg.highlighted) {
          return <span key={seg.cpStart}>{seg.text}</span>;
        }
        const isFirst = !firstSeen;
        firstSeen = true;
        return (
          <mark
            key={`${animationKey}-${seg.cpStart}`}
            className="highlight"
            ref={isFirst ? firstMarkRef : undefined}
            // fieldId comes from catalog data at runtime — never a literal here
            data-field-id={seg.fieldId}
          >
            {seg.text}
          </mark>
        );
      })}
      {segments.length === 0 && text}
    </span>
  );
}
