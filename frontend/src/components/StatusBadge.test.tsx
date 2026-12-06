import { render, screen } from '@testing-library/react';
import { describe, it, expect } from 'vitest';
import { StatusBadge } from './StatusBadge';

describe('StatusBadge', () => {
  it('shows "Extracted" text for extracted status', () => {
    render(<StatusBadge status="extracted" />);
    expect(screen.getByText('Extracted')).toBeInTheDocument();
  });

  it('shows "Unknown" text for unknown status', () => {
    render(<StatusBadge status="unknown" />);
    expect(screen.getByText('Unknown')).toBeInTheDocument();
  });

  it('shows "Conflict" text for conflict status', () => {
    render(<StatusBadge status="conflict" />);
    expect(screen.getByText('Conflict')).toBeInTheDocument();
  });

  it('renders an icon alongside the text label (not colour only)', () => {
    const { container } = render(<StatusBadge status="conflict" />);
    // Icon SVG must be present
    expect(container.querySelector('svg')).not.toBeNull();
    // Text must also be present
    expect(screen.getByText('Conflict')).toBeInTheDocument();
  });
});
