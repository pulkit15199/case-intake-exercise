import { render, screen } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import { NoCasesState } from './NoCasesState';

describe('NoCasesState', () => {
  it('shows the main heading', () => {
    render(<NoCasesState flags={[]} />);
    expect(screen.getByRole('heading', { name: /no reportable case found/i })).toBeInTheDocument();
  });

  it('tells the reviewer the document text is still visible', () => {
    render(<NoCasesState flags={[]} />);
    expect(screen.getByText(/source text is still visible/i)).toBeInTheDocument();
  });

  it('renders each flag as a list item', () => {
    render(<NoCasesState flags={['no_patient', 'no_adverse_event', 'product_quality_complaint_only']} />);
    expect(screen.getByText('no_patient')).toBeInTheDocument();
    expect(screen.getByText('no_adverse_event')).toBeInTheDocument();
    expect(screen.getByText('product_quality_complaint_only')).toBeInTheDocument();
  });

  it('hides the flags section entirely when flags is empty', () => {
    render(<NoCasesState flags={[]} />);
    expect(screen.queryByText(/document flags/i)).not.toBeInTheDocument();
    expect(screen.queryByRole('list')).not.toBeInTheDocument();
  });

  it('shows a flags section heading when flags are present', () => {
    render(<NoCasesState flags={['no_patient']} />);
    expect(screen.getByRole('heading', { name: /document flags/i })).toBeInTheDocument();
  });
});
