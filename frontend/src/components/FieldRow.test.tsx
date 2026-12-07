import { render, screen, fireEvent, act } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import { FieldRow } from './FieldRow';
import type { CatalogField, CaseField } from '../api/types';

const stringField: CatalogField = {
  id: 'patient_initials',
  label: 'Patient initials',
  section: 'patient',
  type: 'string',
};

const extractedWithProvenance: CaseField = {
  status: 'extracted',
  value: 'MK',
  confidence: 'high',
  provenance: [{ quote: 'Mrs M.K', start: 10, end: 17 }],
};

const extractedNoProvenance: CaseField = {
  status: 'extracted',
  value: 'MK',
  confidence: 'high',
  provenance: [],
};

const unknownField: CaseField = {
  status: 'unknown',
};

function renderRow(
  field: CaseField,
  opts: { isSelected?: boolean; isAttention?: boolean; onSelect?: () => void } = {},
) {
  const onSelect = opts.onSelect ?? vi.fn();
  return render(
    <FieldRow
      catalogField={stringField}
      field={field}
      isSelected={opts.isSelected ?? false}
      isAttention={opts.isAttention ?? false}
      onSelect={onSelect}
    />,
  );
}

// ── Quote preview ─────────────────────────────────────────────────────────────

describe('FieldRow — quote preview', () => {
  it('shows the provenance quote text for extracted fields', () => {
    renderRow(extractedWithProvenance);
    expect(screen.getByText(/Mrs M\.K/)).toBeInTheDocument();
  });

  it('renders a "Jump to source" button when provenance is present', () => {
    renderRow(extractedWithProvenance);
    expect(screen.getByRole('button', { name: /jump to source/i })).toBeInTheDocument();
  });

  it('does not render a jump button when there is no provenance', () => {
    renderRow(extractedNoProvenance);
    expect(screen.queryByRole('button', { name: /jump/i })).toBeNull();
  });

  it('does not render a jump button for unknown fields', () => {
    renderRow(unknownField);
    expect(screen.queryByRole('button', { name: /jump/i })).toBeNull();
  });

  it('Jump button calls onSelect when clicked', () => {
    const onSelect = vi.fn();
    renderRow(extractedWithProvenance, { onSelect });
    act(() => {
      fireEvent.click(screen.getByRole('button', { name: /jump to source/i }));
    });
    expect(onSelect).toHaveBeenCalledOnce();
  });

  it('Jump button click does not bubble to trigger a double-select', () => {
    const onSelect = vi.fn();
    renderRow(extractedWithProvenance, { onSelect });
    act(() => {
      fireEvent.click(screen.getByRole('button', { name: /jump to source/i }));
    });
    // stopPropagation prevents the outer row click from also firing
    expect(onSelect).toHaveBeenCalledTimes(1);
  });

  it('renders a title attribute with the full quote text for hover', () => {
    const { container } = renderRow(extractedWithProvenance);
    const quoteSpan = container.querySelector('[title]');
    expect(quoteSpan?.getAttribute('title')).toContain('Mrs M.K');
  });
});

// ── data-attention attribute ──────────────────────────────────────────────────

describe('FieldRow — data-attention', () => {
  it('sets data-attention="true" when isAttention is true', () => {
    const { container } = renderRow(unknownField, { isAttention: true });
    const row = container.querySelector('[role="button"]');
    expect(row?.getAttribute('data-attention')).toBe('true');
  });

  it('omits data-attention when isAttention is false', () => {
    const { container } = renderRow(extractedWithProvenance, { isAttention: false });
    const row = container.querySelector('[role="button"]');
    expect(row?.hasAttribute('data-attention')).toBe(false);
  });
});
