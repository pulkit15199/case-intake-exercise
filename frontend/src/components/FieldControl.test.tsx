import { render, screen } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import { formatDate, FieldControl } from './FieldControl';
import type { CatalogField } from '../api/types';

const dateField: CatalogField = {
  id: 'some_date',
  label: 'Some date',
  section: 'report',
  type: 'date',
};

// ── formatDate unit tests ─────────────────────────────────────────────────────

describe('formatDate', () => {
  it('formats 2026-03-02 as an unambiguous date containing the month name', () => {
    const result = formatDate('2026-03-02');
    // Must contain "Mar" (or similar month abbreviation) — never bare numbers only
    expect(result).toMatch(/Mar/i);
    expect(result).toContain('2026');
    expect(result).toMatch(/\b2\b/);           // day "2", not "02"
  });

  it('formats 2026-12-25 as a December date', () => {
    const result = formatDate('2026-12-25');
    expect(result).toMatch(/Dec/i);
    expect(result).toContain('2026');
  });

  it('never produces the ambiguous MM/DD/YYYY or DD/MM/YYYY pattern', () => {
    // 2026-01-02 could be Jan 2 or Feb 1 in numeric formats
    const result = formatDate('2026-01-02');
    // Result must NOT look like "01/02/2026" or "02/01/2026"
    expect(result).not.toMatch(/^\d{1,2}\/\d{1,2}\/\d{4}$/);
  });

  it('returns empty string for empty input', () => {
    expect(formatDate('')).toBe('');
  });

  it('returns the original string for an unparseable value', () => {
    expect(formatDate('not-a-date')).toBe('not-a-date');
  });
});

// ── FieldControl date rendering ───────────────────────────────────────────────

describe('FieldControl — date type', () => {
  it('renders an <input type="date"> bound to the ISO value', () => {
    const { container } = render(<FieldControl field={dateField} value="2026-03-02" />);
    const input = container.querySelector('input[type="date"]') as HTMLInputElement | null;
    expect(input).not.toBeNull();
    expect(input?.value).toBe('2026-03-02');
  });

  it('shows the formatted date text alongside the input', () => {
    render(<FieldControl field={dateField} value="2026-03-02" />);
    // The formatted span should contain the month name, making the date unambiguous
    const formatted = document.querySelector('[aria-hidden="true"]');
    expect(formatted?.textContent).toMatch(/Mar/i);
    expect(formatted?.textContent).toContain('2026');
  });

  it('renders both the input and the formatted span together', () => {
    const { container } = render(<FieldControl field={dateField} value="2026-03-02" />);
    expect(container.querySelector('input[type="date"]')).not.toBeNull();
    expect(container.querySelector('[aria-hidden="true"]')).not.toBeNull();
  });

  it('shows "(no date)" for an empty value and renders no input', () => {
    const { container } = render(<FieldControl field={dateField} value="" />);
    expect(screen.getByText('(no date)')).toBeInTheDocument();
    expect(container.querySelector('input[type="date"]')).toBeNull();
  });
});
