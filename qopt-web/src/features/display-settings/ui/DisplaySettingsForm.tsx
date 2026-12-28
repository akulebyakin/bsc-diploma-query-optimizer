import {
  densityOptions,
  motionOptions,
  SCALE_MAX,
  SCALE_MIN,
  SCALE_STEP,
  themeOptions,
  useDisplayStore,
} from '@/shared/lib/display';
import { Button, InfoTip, SegmentedControl } from '@/shared/ui';
import styles from './DisplaySettingsForm.module.css';

const percent = (scale: number) => Math.round(scale * 100);

/**
 * SCR-16 Display settings (ADR 0014): text size, theme, density and motion. Every change applies at once and is
 * saved on this device; there is no Save button, so nothing can be lost by leaving the page.
 */
export function DisplaySettingsForm() {
  const settings = useDisplayStore();
  const { update, reset } = settings;
  return (
    <form className={styles.form} aria-label="Display settings" onSubmit={(e) => e.preventDefault()}>
      <div className={styles.field}>
        <span className={styles.labelRow}>
          <label htmlFor="display-scale" className={styles.label}>
            Text size
          </label>
          <InfoTip>Text and layout grow together, from 90 % to 150 %.</InfoTip>
        </span>
        <div className={styles.scaleRow}>
          <input
            id="display-scale"
            className={styles.range}
            type="range"
            min={percent(SCALE_MIN)}
            max={percent(SCALE_MAX)}
            step={percent(SCALE_STEP)}
            value={percent(settings.scale)}
            aria-valuetext={`${percent(settings.scale)} %`}
            aria-describedby="display-scale-hint"
            onChange={(e) => update({ scale: Number(e.target.value) / 100 })}
          />
          <output htmlFor="display-scale" className={styles.value}>
            {percent(settings.scale)} %
          </output>
        </div>
        <span id="display-scale-hint" className="visually-hidden">
          Text and layout grow together, from 90 % to 150 %.
        </span>
      </div>
      <SegmentedControl
        legend="Theme"
        name="display-theme"
        value={settings.theme}
        options={themeOptions}
        onChange={(theme) => update({ theme })}
        hint="System follows the light or dark setting of this device."
      />
      <SegmentedControl
        legend="Density"
        name="display-density"
        value={settings.density}
        options={densityOptions}
        onChange={(density) => update({ density })}
        hint="Compact shows more rows; buttons keep their size."
      />
      <SegmentedControl
        legend="Motion"
        name="display-motion"
        value={settings.motion}
        options={motionOptions}
        onChange={(motion) => update({ motion })}
        hint="Reduce motion turns off the slide and fade of panes, dialogs and messages."
      />
      <div className={styles.footer}>
        <p className={styles.saved} role="status">
          Saved on this device.
        </p>
        <Button onClick={reset}>Reset to defaults</Button>
      </div>
    </form>
  );
}
