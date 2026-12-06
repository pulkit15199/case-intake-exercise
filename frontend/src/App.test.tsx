/**
 * Tests for App-level states: loading, error, empty, and success.
 *
 * Root cause of the tricky setup: App calls THREE useApi hooks unconditionally
 * (catalog, docs list, document).  Even when only the loading state is under
 * test, fetchDocument() fires immediately (with an empty document id).  If
 * the mock returns undefined instead of a Promise, useApi crashes.
 *
 * Fix: beforeEach sets ALL THREE mocks to never-resolving promises, then
 * individual tests override only the ones relevant to their scenario.
 */
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, it, expect, vi, beforeEach } from 'vitest';
import App from './App';
import type { CatalogResponse, DocumentSummary, DocumentDetail } from './api/types';

// ── Mock the entire API client ────────────────────────────────────────────────
vi.mock('./api/client');

// Import the mocked references AFTER vi.mock (which is hoisted above imports).
import { fetchCatalog, fetchDocuments, fetchDocument } from './api/client';

// ── Minimal fixtures ──────────────────────────────────────────────────────────

const minCatalog: CatalogResponse = {
  catalogVersion: '1.0',
  confidenceLevels: ['high', 'medium', 'low'],
  sections: [{ id: 'patient', label: 'Patient' }],
  fields: [],
  offsetNote: '',
};

const minDocs: DocumentSummary[] = [
  { id: 'D01', title: 'Side effects report', caseCount: 0, flags: [] },
];

const minDocDetail: DocumentDetail = {
  id: 'D01',
  text: 'Patient text goes here.',
  extraction: null,
};

// ── beforeEach: reset all, then give every mock a safe pending default ────────
//
// vi.resetAllMocks() clears implementations (mocks return undefined).
// We then immediately set all three to never-resolving promises so the
// component doesn't crash even when a test doesn't care about one of them.

beforeEach(() => {
  vi.resetAllMocks();
  const pending = (): Promise<never> => new Promise(() => {});
  vi.mocked(fetchCatalog).mockImplementation(pending);
  vi.mocked(fetchDocuments).mockImplementation(pending);
  vi.mocked(fetchDocument).mockImplementation(pending);
});

// ── Loading state ─────────────────────────────────────────────────────────────

describe('App — loading state', () => {
  it('shows a loading skeleton while catalog and document list are fetching', () => {
    // Default beforeEach mocks (pending) are exactly what we need.
    render(<App />);
    // SkeletonBlock renders with role="status" aria-label="Loading…"
    expect(screen.getByRole('status', { name: /loading/i })).toBeInTheDocument();
  });
});

// ── Catalog error ─────────────────────────────────────────────────────────────

describe('App — catalog error', () => {
  beforeEach(() => {
    vi.mocked(fetchCatalog).mockRejectedValue(new Error('500 Internal Server Error'));
    vi.mocked(fetchDocuments).mockRejectedValue(new Error('500 Internal Server Error'));
    // fetchDocument stays as the pending default from outer beforeEach
  });

  it('shows an error message for the catalog', async () => {
    render(<App />);
    await waitFor(() =>
      expect(screen.getByText('Could not load catalog')).toBeInTheDocument(),
    );
  });

  it('shows the raw error text', async () => {
    render(<App />);
    await waitFor(() =>
      expect(screen.getByText('500 Internal Server Error')).toBeInTheDocument(),
    );
  });

  it('renders a Retry button', async () => {
    render(<App />);
    await waitFor(() => screen.getByRole('button', { name: /retry/i }));
    expect(screen.getByRole('button', { name: /retry/i })).toBeInTheDocument();
  });

  it('re-fetches catalog when Retry is clicked', async () => {
    const user = userEvent.setup();
    render(<App />);
    await waitFor(() => screen.getByRole('button', { name: /retry/i }));
    await user.click(screen.getByRole('button', { name: /retry/i }));
    // fetchCatalog: at least initial call + retry call
    expect(vi.mocked(fetchCatalog).mock.calls.length).toBeGreaterThanOrEqual(2);
  });
});

// ── Document list error ───────────────────────────────────────────────────────

describe('App — document list error', () => {
  it('shows an error message for the document list', async () => {
    vi.mocked(fetchCatalog).mockResolvedValue(minCatalog);
    vi.mocked(fetchDocuments).mockRejectedValue(new Error('Network failure'));
    // fetchDocument stays pending

    render(<App />);

    await waitFor(() =>
      expect(screen.getByText('Could not load document list')).toBeInTheDocument(),
    );
  });

  it('shows a Retry button for the document list error', async () => {
    vi.mocked(fetchCatalog).mockResolvedValue(minCatalog);
    vi.mocked(fetchDocuments).mockRejectedValue(new Error('err'));

    render(<App />);

    await waitFor(() => screen.getByRole('button', { name: /retry/i }));
    expect(screen.getByRole('button', { name: /retry/i })).toBeInTheDocument();
  });
});

// ── Empty document list ───────────────────────────────────────────────────────

describe('App — empty document list', () => {
  it('shows the empty state when documents array is empty', async () => {
    vi.mocked(fetchCatalog).mockResolvedValue(minCatalog);
    vi.mocked(fetchDocuments).mockResolvedValue([]);

    render(<App />);

    await waitFor(() =>
      expect(screen.getByText(/no documents found/i)).toBeInTheDocument(),
    );
  });

  it('hints the user to add .txt files', async () => {
    vi.mocked(fetchCatalog).mockResolvedValue(minCatalog);
    vi.mocked(fetchDocuments).mockResolvedValue([]);

    render(<App />);

    await waitFor(() => expect(screen.getByText(/\.txt/)).toBeInTheDocument());
  });
});

// ── Document loaded ───────────────────────────────────────────────────────────

describe('App — document loaded', () => {
  beforeEach(() => {
    vi.mocked(fetchCatalog).mockResolvedValue(minCatalog);
    vi.mocked(fetchDocuments).mockResolvedValue(minDocs);
    vi.mocked(fetchDocument).mockResolvedValue(minDocDetail);
  });

  it('renders the document selector in the top bar', async () => {
    render(<App />);
    await waitFor(() => screen.getByRole('combobox', { name: /select document/i }));
    expect(screen.getByRole('combobox', { name: /select document/i })).toBeInTheDocument();
  });

  it('shows the document title in the selector option', async () => {
    render(<App />);
    // The title appears in an <option> inside the document <select>
    await waitFor(() => screen.getByRole('option', { name: /side effects report/i }));
    expect(screen.getByRole('option', { name: /side effects report/i })).toBeInTheDocument();
  });

  it('renders the document text in the left pane', async () => {
    render(<App />);
    await waitFor(() => screen.getByText(/patient text goes here/i));
    expect(screen.getByText(/patient text goes here/i)).toBeInTheDocument();
  });
});
