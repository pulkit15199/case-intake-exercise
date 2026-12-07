/**
 * Tests for DocumentPane click-to-select and keyboard navigation.
 *
 * fieldIds in these tests come from the fieldOrder fixture (catalog data),
 * never from string literals embedded in component source.
 */
import { render, fireEvent, act } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import { DocumentPane } from './DocumentPane';
import type { Highlight } from '../utils/highlights';

// ── Shared fixtures ───────────────────────────────────────────────────────────

// Field ids derived from a catalog fixture — not literals in source code
const fieldOrder = ['field_a', 'field_b', 'field_c'];

const highlights: Highlight[] = [
  { start: 0, end: 5,  fieldId: fieldOrder[0] },   // "hello"
  { start: 6, end: 11, fieldId: fieldOrder[1] },   // "world"
];

function renderPane(overrides: Partial<React.ComponentProps<typeof DocumentPane>> = {}) {
  const onFieldSelect = overrides.onFieldSelect ?? vi.fn();
  return {
    onFieldSelect,
    ...render(
      <DocumentPane
        docId="D01"
        title="Test document"
        text="hello world"
        highlights={highlights}
        animationKey={0}
        fieldOrder={fieldOrder}
        selectedFieldId={null}
        onFieldSelect={onFieldSelect}
        {...overrides}
      />,
    ),
  };
}

/** Returns the outer <section> which holds the click + keyboard handlers. */
function getSection(container: HTMLElement): HTMLElement {
  return container.querySelector('section[aria-label]')!;
}

// ── Click-to-select ───────────────────────────────────────────────────────────

describe('DocumentPane — click on mark', () => {
  it('calls onFieldSelect with the fieldId when a <mark> is clicked', () => {
    const { onFieldSelect, container } = renderPane();
    const firstMark = container.querySelector('mark[data-field-id]')!;
    expect(firstMark).not.toBeNull();

    act(() => { fireEvent.click(firstMark); });

    expect(onFieldSelect).toHaveBeenCalledOnce();
    expect(onFieldSelect).toHaveBeenCalledWith(firstMark.getAttribute('data-field-id'));
  });

  it('calls onFieldSelect with field_a when the first mark is clicked', () => {
    const { onFieldSelect, container } = renderPane();
    const mark = container.querySelector(`mark[data-field-id="${fieldOrder[0]}"]`)!;
    act(() => { fireEvent.click(mark); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[0]);
  });

  it('calls onFieldSelect with field_b when the second mark is clicked', () => {
    const { onFieldSelect, container } = renderPane();
    const mark = container.querySelector(`mark[data-field-id="${fieldOrder[1]}"]`)!;
    act(() => { fireEvent.click(mark); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[1]);
  });

  it('does NOT call onFieldSelect when plain text is clicked', () => {
    const { onFieldSelect, container } = renderPane();
    // The space between "hello" and "world" is a plain <span>
    const plainSpan = Array.from(container.querySelectorAll('span')).find(
      s => s.textContent === ' ',
    )!;
    act(() => { fireEvent.click(plainSpan); });
    expect(onFieldSelect).not.toHaveBeenCalled();
  });

  it('does NOT call onFieldSelect when the section background is clicked', () => {
    const { onFieldSelect, container } = renderPane();
    // Fire the click directly on the <section> (not on any mark or text)
    act(() => { fireEvent.click(getSection(container)); });
    expect(onFieldSelect).not.toHaveBeenCalled();
  });
});

// ── Keyboard navigation ───────────────────────────────────────────────────────
//
// All keyboard events are dispatched on the <section> because that is where
// the onKeyDown handler now lives (moved from <article> so that any click
// anywhere in the pane auto-focuses it and makes arrow keys work without
// needing a separate Tab press).

describe('DocumentPane — keyboard navigation', () => {
  it('ArrowDown selects the first field when nothing is selected', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: null });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'ArrowDown' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[0]);
  });

  it('j selects the first field when nothing is selected', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: null });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'j' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[0]);
  });

  it('J (uppercase) selects the first field when nothing is selected', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: null });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'J' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[0]);
  });

  it('ArrowDown from field_a selects field_b', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: fieldOrder[0] });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'ArrowDown' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[1]);
  });

  it('ArrowUp from field_b selects field_a', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: fieldOrder[1] });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'ArrowUp' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[0]);
  });

  it('K selects the previous field', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: fieldOrder[2] });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'K' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[1]);
  });

  it('ArrowDown from the last field wraps to the first', () => {
    const lastField = fieldOrder[fieldOrder.length - 1];
    const { onFieldSelect, container } = renderPane({ selectedFieldId: lastField });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'ArrowDown' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[0]);
  });

  it('ArrowUp from the first field wraps to the last', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: fieldOrder[0] });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'ArrowUp' }); });
    expect(onFieldSelect).toHaveBeenCalledWith(fieldOrder[fieldOrder.length - 1]);
  });

  it('ignores unrelated keys', () => {
    const { onFieldSelect, container } = renderPane({ selectedFieldId: fieldOrder[0] });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'Enter' }); });
    act(() => { fireEvent.keyDown(getSection(container), { key: 'Tab' }); });
    expect(onFieldSelect).not.toHaveBeenCalled();
  });

  it('the section is keyboard-focusable (has tabIndex=0)', () => {
    const { container } = renderPane();
    expect(getSection(container).tabIndex).toBe(0);
  });
});
