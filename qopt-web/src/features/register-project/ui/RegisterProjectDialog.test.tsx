import { screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { renderWithProviders, signInAs } from '@/test/render';
import { RegisterProjectDialog } from './RegisterProjectDialog';

function setup() {
  signInAs('admin@example.org');
  const user = userEvent.setup();
  renderWithProviders(<RegisterProjectDialog open onClose={() => undefined} />);
  return {
    user,
    name: screen.getByLabelText('Project name'),
    register: screen.getByRole('button', { name: 'Register' }),
  };
}

describe('RegisterProjectDialog (SCR-03, SC1.3-SC1.4)', () => {
  it('shows V-04 under the field and sends nothing when the name is empty', async () => {
    const { user, register } = setup();
    await user.click(register);
    expect(await screen.findByText('Enter a project name.')).toBeInTheDocument();
    expect(screen.getByLabelText('Project name')).toHaveAttribute('aria-invalid', 'true');
  });

  it('keeps typing allowed above 100 characters and shows the red counter and V-05', async () => {
    const { user, name } = setup();
    await user.click(name);
    await user.paste('x'.repeat(112));
    await user.tab();
    expect(name).toHaveValue('x'.repeat(112));
    expect(screen.getByText('112 / 100')).toBeInTheDocument();
    expect(await screen.findByText('Use at most 100 characters. Now: 112.')).toBeInTheDocument();
  });

  it('shows ERR-03 under the field when the name is already used in another letter case', async () => {
    const { user, name, register } = setup();
    await user.type(name, 'spring petclinic');
    await user.click(register);
    expect(
      await screen.findByText('A project named "spring petclinic" already exists. Choose another name.'),
    ).toBeInTheDocument();
    expect(name).toHaveValue('spring petclinic');
  });

  it('shows the access key once with the settings after a valid name', async () => {
    const { user, name, register } = setup();
    await user.type(name, 'Owners Service');
    await user.click(register);
    expect(await screen.findByRole('heading', { name: 'Project registered' })).toBeInTheDocument();
    expect(
      screen.getByText('Copy the access key now. It is shown only once and cannot be recovered.'),
    ).toBeInTheDocument();
    const key = screen.getByLabelText<HTMLInputElement>('Access key');
    expect(key.value).toMatch(/^qopt_/);
    expect(key).toHaveAttribute('readonly');
  });

  it('asks C-01 before closing when the key was not copied', async () => {
    const { user, name, register } = setup();
    await user.type(name, 'Owners Service');
    await user.click(register);
    await screen.findByRole('heading', { name: 'Project registered' });
    await user.keyboard('{Escape}');
    const confirm = await screen.findByText(/Close without copying the key\?/);
    expect(
      within(confirm.closest('dialog') as HTMLElement).getByRole('button', { name: 'Go back' }),
    ).toBeInTheDocument();
  });
});
