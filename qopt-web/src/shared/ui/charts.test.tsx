import { fireEvent, render, screen } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import { linePath } from './chart-path';
import { AreaChart, Dumbbell, Sparkline } from './charts';

describe('small charts (ADR 0062)', () => {
  it('scales a line between the smallest and the largest value', () => {
    expect(linePath([0, 10], 100, 20)).toBe('M0.0 18.0 L100.0 2.0');
    expect(linePath([], 100, 20)).toBe('');
  });

  it('names both values of a dumbbell and leaves a sparkline to the number next to it', () => {
    const { container } = render(
      <>
        <Dumbbell before={14.2} after={3.1} max={16} color="green" label="14.2 ms before, 3.1 ms after" />
        <Sparkline values={[1, 3, 2]} color="red" />
        <Sparkline values={[1]} color="red" />
      </>,
    );
    expect(screen.getByRole('img', { name: '14.2 ms before, 3.1 ms after' })).toBeInTheDocument();
    expect(container.querySelectorAll('svg[aria-hidden="true"]')).toHaveLength(1);
  });

  it('shows the value of an area chart under the mouse and hides it again (ADR 0100)', () => {
    render(<AreaChart values={[1, 5, 2]} label="Queries" points={['one', 'two', 'three']} />);
    const chart = screen.getByRole('img', { name: 'Queries' });
    chart.getBoundingClientRect = () => ({ left: 100, width: 200 }) as DOMRect;
    fireEvent.mouseMove(chart, { clientX: 210 });
    expect(screen.getByText('two')).toBeInTheDocument();
    fireEvent.mouseMove(chart, { clientX: 300 });
    expect(screen.getByText('three')).toBeInTheDocument();
    fireEvent.mouseLeave(chart);
    expect(screen.queryByText('three')).toBeNull();
  });
});
