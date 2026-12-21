import { themeOptions, useDisplayStore } from '@/shared/lib/display';
import { SegmentedControl } from '@/shared/ui';

/** Theme in the account menu (D20), icons only; the same setting as on SCR-16 Display settings. */
export function ThemeSwitch() {
  const theme = useDisplayStore((s) => s.theme);
  const update = useDisplayStore((s) => s.update);
  return (
    <SegmentedControl
      legend="Theme"
      name="theme"
      value={theme}
      options={themeOptions}
      onChange={(value) => update({ theme: value })}
      iconOnly
    />
  );
}
