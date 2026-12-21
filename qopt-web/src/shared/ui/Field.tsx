import {
  forwardRef,
  useId,
  useState,
  type InputHTMLAttributes,
  type ReactNode,
  type SelectHTMLAttributes,
  type TextareaHTMLAttributes,
} from 'react';
import { cx } from '@/shared/lib/cx';
import styles from './Field.module.css';
import { Icon } from './Icon';
import { InfoTip } from './InfoTip';

interface FieldShellProps {
  id: string;
  label: string;
  hint?: ReactNode;
  error?: string | undefined;
  counter?: { value: number; max: number };
  children: ReactNode;
  className?: string;
}

/**
 * Label, control, error (red border + icon + text, 5.11) and an optional counter. The hint sits behind an "i" next
 * to the label and stays in the field's description for screen readers.
 */
export function FieldShell({ id, label, hint, error, counter, children, className }: FieldShellProps) {
  const over = counter ? counter.value > counter.max : false;
  return (
    <div className={cx(styles.field, className)}>
      <div className={styles.labelRow}>
        <span className={styles.labelWithInfo}>
          <label htmlFor={id} className={styles.label}>
            {label}
          </label>
          {hint ? <InfoTip>{hint}</InfoTip> : null}
        </span>
        {counter ? (
          <span id={`${id}-counter`} className={cx(styles.counter, over && styles.counterOver)}>
            {counter.value} / {counter.max}
          </span>
        ) : null}
      </div>
      {counter ? (
        // Read with the field (aria-describedby) on focus; announced only when the limit is reached or passed,
        // not on every key (4.1.3).
        <span className="visually-hidden" aria-live="polite">
          {over
            ? `More than ${counter.max} characters.`
            : counter.value === counter.max
              ? `Limit of ${counter.max} characters reached.`
              : ''}
        </span>
      ) : null}
      {children}
      {hint ? (
        <span id={`${id}-hint`} className="visually-hidden">
          {hint}
        </span>
      ) : null}
      {error ? (
        <p id={`${id}-error`} className={styles.error}>
          <Icon name="circle-alert" />
          {error}
        </p>
      ) : null}
    </div>
  );
}

function describedBy(id: string, hint: unknown, error: unknown, counter: unknown) {
  return (
    [error ? `${id}-error` : null, hint ? `${id}-hint` : null, counter ? `${id}-counter` : null]
      .filter(Boolean)
      .join(' ') || undefined
  );
}

interface TextFieldProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'id'> {
  label: string;
  hint?: ReactNode;
  error?: string | undefined;
  counterMax?: number;
  counterValue?: number;
  /** Password field with a "Show"/"Hide" toggle (SCR-01). */
  revealable?: boolean;
}

export const TextField = forwardRef<HTMLInputElement, TextFieldProps>(function TextField(
  { label, hint, error, counterMax, counterValue, revealable, type = 'text', className, ...rest },
  ref,
) {
  const id = useId();
  const [shown, setShown] = useState(false);
  const counter = counterMax !== undefined ? { value: counterValue ?? 0, max: counterMax } : undefined;
  return (
    <FieldShell id={id} label={label} hint={hint} error={error} counter={counter} className={className}>
      <div className={styles.inputWrap}>
        <input
          ref={ref}
          id={id}
          type={revealable && shown ? 'text' : type}
          className={cx(styles.control, error && styles.invalid, revealable && styles.withToggle)}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy(id, hint, error, counter)}
          {...rest}
        />
        {revealable ? (
          <button
            type="button"
            className={styles.toggle}
            onClick={() => setShown((v) => !v)}
            aria-pressed={shown}
            aria-label={shown ? 'Hide password' : 'Show password'}
          >
            {shown ? 'Hide' : 'Show'}
          </button>
        ) : null}
      </div>
    </FieldShell>
  );
});

interface TextAreaProps extends Omit<TextareaHTMLAttributes<HTMLTextAreaElement>, 'id'> {
  label: string;
  hint?: ReactNode;
  error?: string | undefined;
  counterMax?: number;
  counterValue?: number;
}

export const TextArea = forwardRef<HTMLTextAreaElement, TextAreaProps>(function TextArea(
  { label, hint, error, counterMax, counterValue, className, ...rest },
  ref,
) {
  const id = useId();
  const counter = counterMax !== undefined ? { value: counterValue ?? 0, max: counterMax } : undefined;
  return (
    <FieldShell id={id} label={label} hint={hint} error={error} counter={counter} className={className}>
      <textarea
        ref={ref}
        id={id}
        rows={4}
        className={cx(styles.control, styles.textarea, error && styles.invalid)}
        aria-invalid={error ? true : undefined}
        aria-describedby={describedBy(id, hint, error, counter)}
        {...rest}
      />
    </FieldShell>
  );
});

interface SelectFieldProps extends Omit<SelectHTMLAttributes<HTMLSelectElement>, 'id'> {
  label: string;
  hint?: ReactNode;
  error?: string | undefined;
  options: { value: string; label: string }[];
  placeholder?: string;
}

export const SelectField = forwardRef<HTMLSelectElement, SelectFieldProps>(function SelectField(
  { label, hint, error, options, placeholder, className, ...rest },
  ref,
) {
  const id = useId();
  return (
    <FieldShell id={id} label={label} hint={hint} error={error} className={className}>
      <div className={styles.selectWrap}>
        <select
          ref={ref}
          id={id}
          className={cx(styles.control, styles.select, error && styles.invalid)}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy(id, hint, error, undefined)}
          {...rest}
        >
          {placeholder !== undefined ? <option value="">{placeholder}</option> : null}
          {options.map((o) => (
            <option key={o.value} value={o.value}>
              {o.label}
            </option>
          ))}
        </select>
        <Icon name="chevron-down" className={styles.chevron} />
      </div>
    </FieldShell>
  );
});

interface FilterSelectProps {
  label: string;
  value: string;
  options: { value: string; label: string }[];
  onChange: (value: string) => void;
}

/** Filter bar dropdown: the value is shown inside the control ("Type: All"), the label is its accessible name. */
export function FilterSelect({ label, value, options, onChange }: FilterSelectProps) {
  const id = useId();
  const current = options.find((o) => o.value === value)?.label ?? '';
  return (
    <div className={styles.filter}>
      <span className={styles.filterText} aria-hidden="true">
        <span className={styles.filterLabel}>{label}:</span> {current}
      </span>
      <Icon name="chevron-down" />
      <label htmlFor={id} className="visually-hidden">
        {label}
      </label>
      <select
        id={id}
        className={styles.filterSelect}
        value={value}
        onChange={(e) => onChange(e.target.value)}
      >
        {options.map((o) => (
          <option key={o.value} value={o.value}>
            {o.label}
          </option>
        ))}
      </select>
    </div>
  );
}

interface NumberStepperProps {
  label: string;
  value: string;
  min: number;
  max: number;
  hint?: ReactNode;
  error?: string | undefined;
  onChange: (value: string) => void;
  onBlur?: () => void;
  name?: string;
}

/** Number field with "Fewer runs" / "More runs" buttons (SCR-07). */
export function NumberStepper({
  label,
  value,
  min,
  max,
  hint,
  error,
  onChange,
  onBlur,
  name,
}: NumberStepperProps) {
  const id = useId();
  const n = Number.parseInt(value, 10);
  const step = (delta: number) => {
    const base = Number.isNaN(n) ? min : n;
    onChange(String(Math.min(max, Math.max(min, base + delta))));
  };
  return (
    <FieldShell id={id} label={label} hint={hint} error={error}>
      <div className={styles.stepper}>
        <button
          type="button"
          className={styles.stepButton}
          onClick={() => step(-1)}
          aria-label="Fewer runs"
          disabled={!Number.isNaN(n) && n <= min}
        >
          <Icon name="minus" />
        </button>
        <input
          id={id}
          name={name}
          inputMode="numeric"
          className={cx(styles.control, styles.stepInput, error && styles.invalid)}
          value={value}
          onChange={(e) => onChange(e.target.value)}
          onBlur={onBlur}
          aria-invalid={error ? true : undefined}
          aria-describedby={describedBy(id, hint, error, undefined)}
          aria-valuemin={min}
          aria-valuemax={max}
          role="spinbutton"
          aria-valuenow={Number.isNaN(n) ? undefined : n}
        />
        <button
          type="button"
          className={styles.stepButton}
          onClick={() => step(1)}
          aria-label="More runs"
          disabled={!Number.isNaN(n) && n >= max}
        >
          <Icon name="plus" />
        </button>
      </div>
    </FieldShell>
  );
}

interface CheckboxProps extends Omit<InputHTMLAttributes<HTMLInputElement>, 'type'> {
  label: string;
  description?: string;
}

export const Checkbox = forwardRef<HTMLInputElement, CheckboxProps>(function Checkbox(
  { label, description, ...rest },
  ref,
) {
  const id = useId();
  return (
    <div className={styles.checkbox}>
      <input ref={ref} id={id} type="checkbox" {...rest} />
      <label htmlFor={id}>
        {label}
        {description ? <span className={styles.hint}> {description}</span> : null}
      </label>
    </div>
  );
});
