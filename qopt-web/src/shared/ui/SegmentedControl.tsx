import type { CSSProperties } from 'react';
import { Icon, type IconName } from './Icon';
import { InfoTip } from './InfoTip';
import styles from './SegmentedControl.module.css';

export interface SegmentOption<T extends string> {
  value: T;
  label: string;
  icon?: IconName;
}

interface SegmentedControlProps<T extends string> {
  legend: string;
  name: string;
  value: T;
  options: readonly SegmentOption<T>[];
  onChange: (value: T) => void;
  /** Hint behind an "i" next to the legend, linked with aria-describedby. */
  hint?: string;
  /** Keep the legend for screen readers only, when the place on the page already names the group. */
  hideLegend?: boolean;
  /** Icons only, in one row with a sliding marker; each label stays as the accessible name and tooltip. */
  iconOnly?: boolean;
}

/** Radio group drawn as one row of segments: arrow keys move between choices (native radio behaviour). */
export function SegmentedControl<T extends string>({
  legend,
  name,
  value,
  options,
  onChange,
  hint,
  hideLegend = false,
  iconOnly = false,
}: SegmentedControlProps<T>) {
  const selected = Math.max(
    0,
    options.findIndex((o) => o.value === value),
  );
  const hintId = hint ? `${name}-hint` : undefined;
  const legendId = `${name}-legend`;
  return (
    // Named by the legend text alone, so the "i" button does not become part of the group's name.
    <fieldset className={styles.group} aria-labelledby={legendId} aria-describedby={hintId}>
      <legend className={hideLegend ? 'visually-hidden' : styles.legend}>
        <span id={legendId}>{legend}</span>
        {hint && !hideLegend ? <InfoTip>{hint}</InfoTip> : null}
      </legend>
      <div
        className={iconOnly ? `${styles.options} ${styles.iconOnly}` : styles.options}
        style={iconOnly ? ({ '--count': options.length, '--index': selected } as CSSProperties) : undefined}
      >
        {options.map((o) => (
          <label key={o.value} className={styles.option} title={iconOnly ? o.label : undefined}>
            <input
              type="radio"
              name={name}
              value={o.value}
              checked={value === o.value}
              onChange={() => onChange(o.value)}
            />
            {o.icon ? <Icon name={o.icon} /> : null}
            <span className={iconOnly ? 'visually-hidden' : undefined}>{o.label}</span>
          </label>
        ))}
      </div>
      {hint ? (
        <span id={hintId} className="visually-hidden">
          {hint}
        </span>
      ) : null}
    </fieldset>
  );
}
