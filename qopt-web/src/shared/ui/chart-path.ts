/** SVG path through the values, scaled to the box between their minimum and maximum (a flat series sits low). */
export function linePath(values: number[], width: number, height: number): string {
  if (values.length === 0) return '';
  const max = Math.max(...values);
  const min = Math.min(...values);
  const step = values.length > 1 ? width / (values.length - 1) : 0;
  return values
    .map((v, i) => {
      const y = height - 2 - ((v - min) / (max - min || 1)) * (height - 4);
      return `${i ? 'L' : 'M'}${(i * step).toFixed(1)} ${y.toFixed(1)}`;
    })
    .join(' ');
}
