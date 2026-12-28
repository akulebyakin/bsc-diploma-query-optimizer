import { render } from '@testing-library/react';
import { describe, expect, it } from 'vitest';
import type { ProblemMeasure } from '@/shared/api/types';
import { MeasureValue } from './MeasureValue';

describe('MeasureValue', () => {
  it.each<[ProblemMeasure['unit'], number, string]>([
    ['QUERIES', 1044, '1,044 queries'],
    ['TIMES', 22, '22 times'],
    ['ROWS', 100_000, '100k rows'],
    ['MILLISECONDS', 6138, '6.1 s'],
  ])('shows %s', (unit, value, text) => {
    const { container } = render(<MeasureValue measure={{ unit, value }} />);
    expect(container).toHaveTextContent(text);
    expect(container.textContent).toBe(text);
  });
});
