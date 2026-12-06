import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, it, expect, vi } from 'vitest';
import { ErrorState } from './ErrorState';

describe('ErrorState', () => {
  it('shows "Could not load <label>" in the heading', () => {
    render(<ErrorState label="catalog" message="Network error" onRetry={() => {}} />);
    expect(screen.getByText('Could not load catalog')).toBeInTheDocument();
  });

  it('shows the error message', () => {
    render(<ErrorState label="catalog" message="503 Service Unavailable" onRetry={() => {}} />);
    expect(screen.getByText('503 Service Unavailable')).toBeInTheDocument();
  });

  it('renders a Retry button', () => {
    render(<ErrorState label="x" message="err" onRetry={() => {}} />);
    expect(screen.getByRole('button', { name: /retry/i })).toBeInTheDocument();
  });

  it('calls onRetry when Retry is clicked', async () => {
    const user = userEvent.setup();
    const onRetry = vi.fn();
    render(<ErrorState label="x" message="err" onRetry={onRetry} />);
    await user.click(screen.getByRole('button', { name: /retry/i }));
    expect(onRetry).toHaveBeenCalledOnce();
  });

  it('uses role="alert" so screen readers announce the error', () => {
    const { container } = render(<ErrorState label="x" message="err" onRetry={() => {}} />);
    expect(container.querySelector('[role="alert"]')).not.toBeNull();
  });
});
