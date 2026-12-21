import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { InfoTip } from './InfoTip';

describe('InfoTip', () => {
  it('shows the note on click and hides it on Escape, a second click or a click outside', async () => {
    const user = userEvent.setup();
    render(
      <>
        <InfoTip>The key is shown masked.</InfoTip>
        <p>Outside</p>
      </>,
    );
    const button = screen.getByRole('button', { name: 'More information' });
    expect(button).toHaveAttribute('aria-expanded', 'false');
    expect(screen.queryByRole('note')).toBeNull();

    await user.click(button);
    expect(button).toHaveAttribute('aria-expanded', 'true');
    expect(screen.getByRole('note')).toHaveTextContent('The key is shown masked.');

    await user.keyboard('{Escape}');
    expect(screen.queryByRole('note')).toBeNull();
    expect(button).toHaveFocus();

    await user.click(button);
    await user.click(screen.getByText('Outside'));
    expect(screen.queryByRole('note')).toBeNull();

    await user.click(button);
    await user.click(button);
    expect(screen.queryByRole('note')).toBeNull();
  });
});
