import { render, screen, act, fireEvent } from '@testing-library/react';
import { useState } from 'react';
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

/**
 * Wrapper that holds the controlled selectedFieldId state.
 * Required because FieldsPane's highlight effect only fires when the
 * selectedFieldId *prop* changes — it must be managed by a parent.
 */
function ControlledFieldsPane(
  props: Omit<React.ComponentProps<typeof FieldsPane>, 'selectedFieldId' | 'onSelectField'> & {
    initialFieldId?: string | null;
    onSelectField?: (id: string) => void;
  },
) {
  const [selectedFieldId, setSelectedFieldId] = useState<string | null>(
    props.initialFieldId ?? null,
  );
  return (
    <FieldsPane
      {...props}
      selectedFieldId={selectedFieldId}
      onSelectField={id => { setSelectedFieldId(id); props.onSelectField?.(id); }}
    />
  );
}

// ── Helper: render with no-op controlled props ────────────────────────────────

function renderPane(
  props: Omit<React.ComponentProps<typeof FieldsPane>, 'selectedFieldId' | 'onSelectField'>,
) {
  return render(
    <FieldsPane
      {...props}
      selectedFieldId={null}
      onSelectField={() => {}}
    />,
  );
}

// ── No extraction ─────────────────────────────────────────────────────────────

describe('FieldsPane — no extraction', () => {
  it('shows "no extraction output" message when extraction is null', () => {
    renderPane({ catalog, extraction: null, onHighlightsChange: () => {} });
    expect(screen.getByText(/no extraction output/i)).toBeInTheDocument();
  });

  it('tells the user how to generate extraction', () => {
    renderPane({ catalog, extraction: null, onHighlightsChange: () => {} });
    expect(screen.getByText(/live mode/i)).toBeInTheDocument();
  });
});

// ── No cases ──────────────────────────────────────────────────────────────────

describe('FieldsPane — no cases', () => {
  it('shows the NoCasesState heading when cases array is empty', () => {
    renderPane({ catalog, extraction: extractionNoCases, onHighlightsChange: () => {} });
    expect(screen.getByRole('heading', { name: /no reportable case found/i })).toBeInTheDocument();
  });

  it('renders the extraction flags', () => {
    renderPane({ catalog, extraction: extractionNoCases, onHighlightsChange: () => {} });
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
    renderPane({ catalog: catalogWithUnknown, extraction: extractionWithUnknown, onHighlightsChange: () => {} });
    expect(screen.getByRole('button', { name: /show.*attention/i })).toBeInTheDocument();
  });

  it('shows the count in the button text', () => {
    renderPane({ catalog: catalogWithUnknown, extraction: extractionWithUnknown, onHighlightsChange: () => {} });
    expect(screen.getByText(/1 field.* need/i)).toBeInTheDocument();
  });

  it('enables the attention-first toggle when the button is clicked', () => {
    renderPane({ catalog: catalogWithUnknown, extraction: extractionWithUnknown, onHighlightsChange: () => {} });
    const btn = screen.getByRole('button', { name: /show.*attention/i });
    act(() => { fireEvent.click(btn); });
    expect(screen.getByRole('checkbox')).toBeChecked();
  });

  it('shows "All fields look good" when every field is high-confidence extracted', () => {
    renderPane({ catalog, extraction: extractionWithCase, onHighlightsChange: () => {} });
    expect(screen.getByText('All fields look good')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /show.*attention/i })).toBeNull();
  });
});

// ── With cases ────────────────────────────────────────────────────────────────

describe('FieldsPane — with cases', () => {
  it('renders the catalog field label', () => {
    renderPane({ catalog, extraction: extractionWithCase, onHighlightsChange: () => {} });
    expect(screen.getByText('Patient initials')).toBeInTheDocument();
  });

  it('renders the section heading', () => {
    renderPane({ catalog, extraction: extractionWithCase, onHighlightsChange: () => {} });
    expect(screen.getByRole('heading', { name: 'Patient' })).toBeInTheDocument();
  });

  it('calls onSelectField when a row is clicked', () => {
    const onSelectField = vi.fn();
    render(
      <FieldsPane
        catalog={catalog}
        extraction={extractionWithCase}
        selectedFieldId={null}
        onSelectField={onSelectField}
        onHighlightsChange={() => {}}
      />,
    );
    const row = screen.getByRole('button', { name: /Patient initials: extracted/i });
    act(() => { fireEvent.click(row); });
    expect(onSelectField).toHaveBeenCalledOnce();
    // The value passed comes from catalog data (the field id from the catalog fixture)
    expect(onSelectField).toHaveBeenCalledWith(catalog.fields[0].id);
  });

  it('calls onHighlightsChange with provenance when selectedFieldId prop changes', () => {
    const onHighlightsChange = vi.fn();
    render(
      <ControlledFieldsPane
        catalog={catalog}
        extraction={extractionWithCase}
        onHighlightsChange={onHighlightsChange}
      />,
    );
    // Click the row — ControlledFieldsPane will update selectedFieldId,
    // which triggers the useEffect inside FieldsPane.
    const row = screen.getByRole('button', { name: /Patient initials: extracted/i });
    act(() => { fireEvent.click(row); });

    expect(onHighlightsChange).toHaveBeenCalledOnce();
    const [highlights] = onHighlightsChange.mock.calls[0] as [
      Array<{ start: number; end: number; fieldId?: string }>,
      number,
    ];
    expect(highlights).toHaveLength(1);
    expect(highlights[0]).toMatchObject({ start: 10, end: 17 });
    // fieldId on the highlight comes from the catalog field id, not a literal
    expect(highlights[0].fieldId).toBe(catalog.fields[0].id);
  });
});
