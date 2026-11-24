import { act, fireEvent, render, screen } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { Toaster } from './Toaster';
import { toast, useToastStore } from './toast-store';

/** Moves the fake clock inside act, so the toasts re-render. */
function tick(ms: number) {
  act(() => {
    vi.advanceTimersByTime(ms);
  });
}

describe('Toaster (6.5: 6 s, pause on hover and focus, can be closed)', () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  it('announces toasts politely and removes them after 6 seconds', () => {
    render(<Toaster />);
    act(() => toast.success('Copied.'));
    expect(screen.getByText('Copied.').closest('[aria-live]')).toHaveAttribute('aria-live', 'polite');
    tick(5999);
    expect(screen.getByText('Copied.')).toBeInTheDocument();
    tick(1);
    expect(screen.queryByText('Copied.')).not.toBeInTheDocument();
  });

  it('closes a toast with its close button', () => {
    render(<Toaster />);
    act(() => toast.error('Could not copy.'));
    fireEvent.click(screen.getByRole('button', { name: 'Close message' }));
    expect(screen.queryByText('Could not copy.')).not.toBeInTheDocument();
  });

  it('pauses while hovered and continues with the time that was left', () => {
    render(<Toaster />);
    act(() => toast.success('Saved.'));
    const item = screen.getByText('Saved.').closest('li')!;
    tick(4000);
    fireEvent.mouseEnter(item);
    tick(10_000);
    expect(screen.getByText('Saved.')).toBeInTheDocument();
    fireEvent.mouseLeave(item);
    tick(1900);
    expect(screen.getByText('Saved.')).toBeInTheDocument();
    tick(200);
    expect(screen.queryByText('Saved.')).not.toBeInTheDocument();
  });

  it('pauses while focused', () => {
    render(<Toaster />);
    act(() => toast.success('Saved.'));
    const close = screen.getByRole('button', { name: 'Close message' });
    fireEvent.focus(close);
    tick(7000);
    expect(screen.getByText('Saved.')).toBeInTheDocument();
    fireEvent.blur(close);
    tick(6000);
    expect(screen.queryByText('Saved.')).not.toBeInTheDocument();
  });

  it('shows the same message once and moves it to the end', () => {
    render(<Toaster />);
    act(() => {
      toast.success('A');
      toast.error('B');
      toast.success('A');
    });
    expect(useToastStore.getState().toasts.map((t) => t.message)).toEqual(['B', 'A']);
    expect(screen.getAllByRole('listitem')).toHaveLength(2);
  });
});
