import { Icon, type IconName } from '@/shared/ui';
import { useThemeStore, type ThemeChoice } from '../model/theme-store';
import styles from './ThemeSwitch.module.css';

const options: { value: ThemeChoice; label: string; icon: IconName }[] = [
  { value: 'system', label: 'System', icon: 'monitor' },
  { value: 'light', label: 'Light', icon: 'sun' },
  { value: 'dark', label: 'Dark', icon: 'moon' },
];

/** Radio group: arrow keys move between the three choices (native radio behaviour). */
export function ThemeSwitch() {
  const choice = useThemeStore((s) => s.choice);
  const setChoice = useThemeStore((s) => s.setChoice);
  return (
    <fieldset className={styles.group}>
      <legend className={styles.legend}>Theme</legend>
      <div className={styles.options}>
        {options.map((o) => (
          <label key={o.value} className={styles.option} title={o.label}>
            <input
              type="radio"
              name="theme"
              value={o.value}
              checked={choice === o.value}
              onChange={() => setChoice(o.value)}
            />
            <Icon name={o.icon} />
            <span>{o.label}</span>
          </label>
        ))}
      </div>
    </fieldset>
  );
}
