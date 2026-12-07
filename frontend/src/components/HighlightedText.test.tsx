import { render, screen } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import { HighlightedText } from './HighlightedText';

describe('HighlightedText', () => {
  it('renders plain text with no highlights', () => {
    render(<HighlightedText text="hello world" highlights={[]} />);
    expect(screen.getByText('hello world')).toBeInTheDocument();
    expect(document.querySelector('mark')).toBeNull();
  });

  it('wraps highlighted range in a <mark> element', () => {
    render(<HighlightedText text="hello world" highlights={[{ start: 0, end: 5 }]} />);
    const mark = document.querySelector('mark');
    expect(mark).not.toBeNull();
    expect(mark?.textContent).toBe('hello');
  });

  it('renders both highlighted and plain segments', () => {
    render(<HighlightedText text="the cat sat" highlights={[{ start: 4, end: 7 }]} />);
    expect(document.querySelector('mark')?.textContent).toBe('cat');
    expect(screen.getByText(/the\s*/)).toBeInTheDocument();
  });

  it('calls onFirstHighlight with the first mark element', () => {
    let captured: HTMLElement | null = null;
    render(
      <HighlightedText
        text="hello world"
        highlights={[{ start: 6, end: 11 }]}
        onFirstHighlight={el => { captured = el; }}
      />,
    );
    expect(captured).not.toBeNull();
    expect((captured as HTMLElement | null)?.tagName).toBe('MARK');
  });

  it('calls onFirstHighlight with null when no highlights', () => {
    let called = false;
    render(
      <HighlightedText
        text="hello"
        highlights={[]}
        onFirstHighlight={() => { called = true; }}
      />,
    );
    // onFirstHighlight only fires when the ref is attached; with no marks it won't be called
    expect(called).toBe(false);
  });

  it('handles emoji without splitting the codepoint', () => {
    render(<HighlightedText text={'a\u{1F31F}b'} highlights={[{ start: 1, end: 2 }]} />);
    expect(document.querySelector('mark')?.textContent).toBe('\u{1F31F}');
  });

  it('sets data-field-id on <mark> when the highlight carries a fieldId', () => {
    const { container } = render(
      <HighlightedText
        text="hello world"
        highlights={[{ start: 6, end: 11, fieldId: 'some_catalog_field' }]}
      />,
    );
    const mark = container.querySelector('mark');
    expect(mark).not.toBeNull();
    expect(mark?.dataset.fieldId).toBe('some_catalog_field');
  });

  it('omits data-field-id from <mark> when the highlight has no fieldId', () => {
    const { container } = render(
      <HighlightedText text="hello" highlights={[{ start: 0, end: 5 }]} />,
    );
    const mark = container.querySelector('mark');
    expect(mark).not.toBeNull();
    expect(mark?.hasAttribute('data-field-id')).toBe(false);
  });
});
