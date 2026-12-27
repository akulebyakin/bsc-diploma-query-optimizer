import type { ProblemMeasure } from '@/shared/api/types';
import { formatCompact, formatCount, formatSeconds } from '@/shared/lib/format';

/** The one number of a problem in a list row (ADR 0081): "44", "22 times", "100k rows", "6.1 s". */
export function MeasureValue({ measure }: { measure: ProblemMeasure }) {
  const value = Math.round(measure.value);
  switch (measure.unit) {
    case 'TIMES':
      return <>{`${formatCount(value)} times`}</>;
    case 'ROWS':
      return <>{`${formatCompact(value)} rows`}</>;
    case 'MILLISECONDS':
      return <>{formatSeconds(measure.value)}</>;
    case 'QUERIES':
      return (
        <>
          {formatCount(value)}
          <span className="visually-hidden"> queries</span>
        </>
      );
    default:
      // a unit added to the contract fails the type check here
      return <>{formatUnknown(measure.unit, value)}</>;
  }
}

const formatUnknown = (_unit: never, value: number) => formatCount(value);
