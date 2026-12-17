import { Icon, type IconName } from './Icon';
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
  /** Hint under the group, linked with aria-describedby. */
  hint?: string;
  /** Keep the legend for screen readers only, when the place on the page already names the group. */
  hideLegend?: boolean;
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
}: SegmentedControlProps<T>) {
  const hintId = hint ? `${name}-hint` : undefined;
  return (
    <fieldset className={styles.group} aria-describedby={hintId}>
      <legend className={hideLegend ? 'visually-hidden' : styles.legend}>{legend}</legend>
      <div className={styles.options}>
        {options.map((o) => (
          <label key={o.value} className={styles.option}>
            <input
              type="radio"
              name={name}
              value={o.value}
              checked={value === o.value}
              onChange={() => onChange(o.value)}
            />
            {o.icon ? <Icon name={o.icon} /> : null}
            <span>{o.label}</span>
          </label>
        ))}
      </div>
      {hint ? (
        <p id={hintId} className={styles.hint}>
          {hint}
        </p>
      ) : null}
    </fieldset>
  );
}
