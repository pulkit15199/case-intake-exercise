import { render, screen, act, fireEvent } from '@testing-library/react';
import { describe, it, expect, vi } from 'vitest';
import { FieldsPane } from './FieldsPane';
import type { CatalogResponse, ExtractionOutput } from '../api/types';

// ── Minimal fixtures ──────────────────────────────────────────────────────────

const catalog: CatalogResponse = {
  catalogVersion: '1.0',
  confidenceLevels: ['high', 'medium', 'low'],
  sections: [{ id: 'patient', label: 'Patient' }],
  fields: [
    {
      id: 'patient_initials',
      label: 'Patient initials',
      section: 'patient',
      type: 'string',
    },
  ],
  offsetNote: '',
};

const extractionWithCase: ExtractionOutput = {
  document_id: 'D01',
  catalog_version: '1.0',
  model: 'test-model',
  flags: [],
  cases: [
    {
      case_index: 0,
      label: 'Mrs M.K.',
      fields: {
        patient_initials: {
          status: 'extracted',
          value: 'MK',
          confidence: 'high',
          provenance: [{ quote: 'Mrs M.K', start: 10, end: 17 }],
        },
      },
    },
  ],
};

const extractionNoCases: ExtractionOutput = {
  document_id: 'D06',
  catalog_version: '1.0',
  model: 'test-model',
  flags: ['no_patient', 'product_quality_complaint_only'],
  cases: [],
};

// ── No extraction ─────────────────────────────────────────────────────────────

describe('FieldsPane — no extraction', () => {
  it('shows "no extraction output" message when extraction is null', () => {
    render(<FieldsPane catalog={catalog} extraction={null} onHighlightsChange={() => {}} />);
    expect(screen.getByText(/no extraction output/i)).toBeInTheDocument();
  });

  it('tells the user how to generate extraction', () => {
    render(<FieldsPane catalog={catalog} extraction={null} onHighlightsChange={() => {}} />);
    expect(screen.getByText(/live mode/i)).toBeInTheDocument();
  });
});

// ── No cases ──────────────────────────────────────────────────────────────────

describe('FieldsPane — no cases', () => {
  it('shows the NoCasesState heading when cases array is empty', () => {
    render(
      <FieldsPane catalog={catalog} extraction={extractionNoCases} onHighlightsChange={() => {}} />,
    );
    expect(screen.getByRole('heading', { name: /no reportable case found/i })).toBeInTheDocument();
  });

  it('renders the extraction flags', () => {
    render(
      <FieldsPane catalog={catalog} extraction={extractionNoCases} onHighlightsChange={() => {}} />,
    );
    expect(screen.getByText('no_patient')).toBeInTheDocument();
    expect(screen.getByText('product_quality_complaint_only')).toBeInTheDocument();
  });
});

// ── Attention button ──────────────────────────────────────────────────────────

const catalogWithUnknown: CatalogResponse = {
  ...catalog,
  fields: [
    { id: 'patient_initials', label: 'Patient initials', section: 'patient', type: 'string' as const },
    { id: 'patient_sex',      label: 'Sex',              section: 'patient', type: 'coded' as const },
  ],
};

const extractionWithUnknown: ExtractionOutput = {
  document_id: 'D01',
  catalog_version: '1.0',
  model: 'test-model',
  flags: [],
  cases: [{
    case_index: 0,
    label: 'Patient',
    fields: {
      patient_initials: {
        status: 'extracted',
        value: 'MK',
        confidence: 'high',
        provenance: [{ quote: 'Mrs M.K', start: 10, end: 17 }],
      },
      patient_sex: { status: 'unknown' },
    },
  }],
};

describe('FieldsPane — attention button', () => {
  it('renders a button when there are attention-needed fields', () => {
    render(
      <FieldsPane catalog={catalogWithUnknown} extraction={extractionWithUnknown} onHighlightsChange={() => {}} />,
    );
    expect(screen.getByRole('button', { name: /show.*attention/i })).toBeInTheDocument();
  });

  it('shows the count in the button text', () => {
    render(
      <FieldsPane catalog={catalogWithUnknown} extraction={extractionWithUnknown} onHighlightsChange={() => {}} />,
    );
    // 1 unknown field → "1 field needs attention"
    expect(screen.getByText(/1 field.* need/i)).toBeInTheDocument();
  });

  it('enables the attention-first toggle when the button is clicked', () => {
    render(
      <FieldsPane catalog={catalogWithUnknown} extraction={extractionWithUnknown} onHighlightsChange={() => {}} />,
    );
    const btn = screen.getByRole('button', { name: /show.*attention/i });
    act(() => { fireEvent.click(btn); });
    // After click the checkbox should be checked
    const checkbox = screen.getByRole('checkbox');
    expect(checkbox).toBeChecked();
  });

  it('shows "All fields look good" when every field is extracted with high confidence', () => {
    render(
      <FieldsPane catalog={catalog} extraction={extractionWithCase} onHighlightsChange={() => {}} />,
    );
    expect(screen.getByText('All fields look good')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /show.*attention/i })).toBeNull();
  });
});

describe('FieldsPane — with cases', () => {
  it('renders the catalog field label', () => {
    render(
      <FieldsPane catalog={catalog} extraction={extractionWithCase} onHighlightsChange={() => {}} />,
    );
    expect(screen.getByText('Patient initials')).toBeInTheDocument();
  });

  it('renders the section heading', () => {
    render(
      <FieldsPane catalog={catalog} extraction={extractionWithCase} onHighlightsChange={() => {}} />,
    );
    expect(screen.getByRole('heading', { name: 'Patient' })).toBeInTheDocument();
  });

  it('shows "All fields look good" when no attention-needed fields exist', () => {
    render(
      <FieldsPane catalog={catalog} extraction={extractionWithCase} onHighlightsChange={() => {}} />,
    );
    expect(screen.getByText('All fields look good')).toBeInTheDocument();
  });

  it('calls onHighlightsChange with provenance when a field row is clicked', () => {
    const onHighlightsChange = vi.fn();
    render(
      <FieldsPane
        catalog={catalog}
        extraction={extractionWithCase}
        onHighlightsChange={onHighlightsChange}
      />,
    );

    // The FieldRow outer button has aria-label "Patient initials: extracted"
    const row = screen.getByRole('button', { name: /Patient initials: extracted/i });

    // Wrap in act so the resulting state updates are flushed before assertions.
    act(() => { fireEvent.click(row); });

    expect(onHighlightsChange).toHaveBeenCalledOnce();
    const [highlights] = onHighlightsChange.mock.calls[0] as [Array<{ start: number; end: number }>, number];
    expect(highlights).toHaveLength(1);
    expect(highlights[0]).toMatchObject({ start: 10, end: 17 });
  });
});
