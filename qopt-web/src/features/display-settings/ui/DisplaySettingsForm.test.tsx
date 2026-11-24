import { fireEvent, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { renderWithProviders } from '@/test/render';
import { DisplaySettingsForm } from './DisplaySettingsForm';

const root = document.documentElement;
const saved = () => (JSON.parse(localStorage.getItem('qopt.display') ?? '{}') as { state?: object }).state;

describe('SCR-15 Display settings form', () => {
  afterEach(() => {
    root.removeAttribute('data-theme');
    root.removeAttribute('data-density');
    root.removeAttribute('data-motion');
    root.style.removeProperty('--display-scale');
  });

  it('shows the four settings with their current values', async () => {
    renderWithProviders(<DisplaySettingsForm />);
    expect(await screen.findByRole('slider', { name: 'Text size' })).toHaveValue('100');
    expect(screen.getByText('100 %')).toBeInTheDocument();
    expect(within(screen.getByRole('group', { name: 'Theme' })).getByLabelText('System')).toBeChecked();
    expect(
      within(screen.getByRole('group', { name: 'Density' })).getByLabelText('Comfortable'),
    ).toBeChecked();
    expect(within(screen.getByRole('group', { name: 'Motion' })).getByLabelText('System')).toBeChecked();
    expect(screen.getByText('Saved on this device.')).toBeInTheDocument();
  });

  it('applies a new text size at once and saves it', async () => {
    renderWithProviders(<DisplaySettingsForm />);
    fireEvent.change(await screen.findByRole('slider', { name: 'Text size' }), { target: { value: '130' } });
    expect(root.style.getPropertyValue('--display-scale')).toBe('1.3');
    expect(screen.getByText('130 %')).toBeInTheDocument();
    expect(saved()).toMatchObject({ scale: 1.3 });
  });

  it('applies theme, density and motion without a reload', async () => {
    const user = userEvent.setup();
    renderWithProviders(<DisplaySettingsForm />);
    await user.click(within(await screen.findByRole('group', { name: 'Theme' })).getByLabelText('Dark'));
    await user.click(within(screen.getByRole('group', { name: 'Density' })).getByLabelText('Compact'));
    await user.click(within(screen.getByRole('group', { name: 'Motion' })).getByLabelText('Reduce motion'));
    expect(root.dataset.theme).toBe('dark');
    expect(root.dataset.density).toBe('compact');
    expect(root.dataset.motion).toBe('reduce');
    expect(saved()).toMatchObject({ theme: 'dark', density: 'compact', motion: 'reduce' });
  });

  it('resets every setting to the defaults', async () => {
    const user = userEvent.setup();
    renderWithProviders(<DisplaySettingsForm />);
    fireEvent.change(await screen.findByRole('slider', { name: 'Text size' }), { target: { value: '150' } });
    await user.click(within(screen.getByRole('group', { name: 'Theme' })).getByLabelText('Light'));
    await user.click(screen.getByRole('button', { name: 'Reset to defaults' }));
    expect(screen.getByRole('slider', { name: 'Text size' })).toHaveValue('100');
    expect(root.hasAttribute('data-theme')).toBe(false);
    expect(root.style.getPropertyValue('--display-scale')).toBe('');
  });
});
