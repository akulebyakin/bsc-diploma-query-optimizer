import type { ProblemMeasure } from '@/shared/api/types';
import { formatCompact, formatCount } from '@/shared/lib/format';

/** The one number of a problem in a list row (ADR 0081): "44", "22 times", "100k rows". */
export function MeasureValue({ measure }: { measure: ProblemMeasure }) {
  const value = Math.round(measure.value);
  switch (measure.unit) {
    case 'TIMES':
      return <>{`${formatCount(value)} times`}</>;
    case 'ROWS':
      return <>{`${formatCompact(value)} rows`}</>;
    default:
      return (
        <>
          {formatCount(value)}
          <span className="visually-hidden"> queries</span>
        </>
      );
  }
}
