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
  /**
   * Called when the user clicks a highlighted passage or uses keyboard
   * navigation to move between fields.  The fieldId value always comes from
   * `data-field-id` on a rendered <mark> element, which itself was set from
   * catalog data — never a string literal in this file.
   */
  onFieldSelect?: (fieldId: string) => void;
  /**
   * Catalog field ids in catalog definition order.  Used by the keyboard
   * handler to determine next/previous field.  Comes from catalog data.
   */
  fieldOrder?: readonly string[];
  /** Currently selected field id — used to anchor keyboard navigation. */
  selectedFieldId?: string | null;
}

export function DocumentPane({
  docId,
  title,
  text,
  highlights,
  animationKey,
  onFieldSelect,
  fieldOrder,
  selectedFieldId,
}: Props) {
  const firstMarkRef = useRef<HTMLElement | null>(null);

  // Scroll the first highlight into view when the selection changes
  useEffect(() => {
    firstMarkRef.current?.scrollIntoView({ behavior: 'smooth', block: 'center' });
  }, [animationKey]);

  const handleFirstHighlight = useCallback((el: HTMLElement | null) => {
    firstMarkRef.current = el;
  }, []);

  // ── Click on a highlighted passage → select its field ──────────────────────
  //
  // The handler lives on the <section> so that ANY click inside the pane
  // (mark or plain text) focuses the section.  Focus is what enables the
  // keyboard handler below to intercept arrow keys instead of letting the
  // browser scroll the pane.

  function handleDocClick(e: React.MouseEvent<HTMLElement>) {
    // Always focus the pane on click so keyboard nav works immediately.
    (e.currentTarget as HTMLElement).focus({ preventScroll: true });

    if (!onFieldSelect) return;
    // Walk up from the click target to find the nearest <mark data-field-id>
    let el: Element | null = e.target as Element;
    while (el && el !== e.currentTarget) {
      if (el.tagName === 'MARK') {
        const fieldId = (el as HTMLElement).dataset.fieldId;
        if (fieldId) {
          onFieldSelect(fieldId);
          return;
        }
      }
      el = el.parentElement;
    }
    // Click landed on plain text — focus only, no field selection
  }

  // ── Keyboard navigation: ↓/J = next field, ↑/K = previous field ────────────
  //
  // The handler is on the same <section> that has tabIndex={0}.  Calling
  // e.preventDefault() here prevents the section (which has overflow-y: auto)
  // from scrolling when it owns the focus.

  function handleKeyDown(e: React.KeyboardEvent<HTMLElement>) {
    if (!onFieldSelect || !fieldOrder || fieldOrder.length === 0) return;

    const isNext = e.key === 'ArrowDown' || e.key === 'j' || e.key === 'J';
    const isPrev = e.key === 'ArrowUp'   || e.key === 'k' || e.key === 'K';
    if (!isNext && !isPrev) return;

    e.preventDefault(); // stop the section from scrolling

    const currentIndex =
      selectedFieldId != null ? fieldOrder.indexOf(selectedFieldId) : -1;

    let nextIndex: number;
    if (isNext) {
      nextIndex = currentIndex < fieldOrder.length - 1 ? currentIndex + 1 : 0;
    } else {
      nextIndex = currentIndex > 0 ? currentIndex - 1 : fieldOrder.length - 1;
    }

    // fieldOrder comes from catalog data at runtime, never a literal
    onFieldSelect(fieldOrder[nextIndex]);
  }

  return (
    /*
      tabIndex={0}  — makes the section focusable so keyboard shortcuts work.
      onClick       — focuses the section on any click (including plain text),
                      so arrow keys work straight after a click without a
                      separate Tab press.
      onKeyDown     — handles ↓/↑/J/K; e.preventDefault() stops this scrollable
                      container from scrolling when it has focus.
    */
    <section
      className={styles.pane}
      aria-label="Source document — click a highlighted passage to select its field, or use ↓/↑ or J/K to navigate"
      tabIndex={0}
      onClick={handleDocClick}
      onKeyDown={handleKeyDown}
    >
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
