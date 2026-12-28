import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { C, ERR, S, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const LEAD = 'tech.lead@example.org';
const REASON = 'The owners list is an admin page.';
const openCount = () => db.projects.find((p) => p.id === 1)!.openProblems;

const pane = (title: string) => screen.findByRole('complementary', { name: `Details: ${title}` });

describe('"Won\'t fix" of a problem (SCR-05, SCR-06, ADR 0099)', () => {
  it('asks a tech lead for the reason, then takes the problem out of the open ones', async () => {
    const user = userEvent.setup();
    const problem = db.problems.find((p) => p.id === 101)!;
    const before = openCount();
    renderApp('/projects/1/problems/101', { as: LEAD });
    const details = await pane(problem.title);
    await user.click(within(details).getByRole('button', { name: "Won't fix" }));

    const dialog = screen.getByRole('dialog', { name: 'Leave this problem as it is?' });
    await user.type(within(dialog).getByRole('textbox', { name: /Reason/ }), 'short');
    await user.click(within(dialog).getByRole('button', { name: "Won't fix" }));
    expect(await within(dialog).findByText(V.V23)).toBeInTheDocument();
    expect(problem.status).toBe('OPEN');

    await user.clear(within(dialog).getByRole('textbox', { name: /Reason/ }));
    await user.type(within(dialog).getByRole('textbox', { name: /Reason/ }), REASON);
    await user.click(within(dialog).getByRole('button', { name: "Won't fix" }));

    expect(await screen.findByText(S.S11)).toBeInTheDocument();
    expect(within(details).getByText(REASON)).toBeInTheDocument();
    expect(within(details).queryByRole('button', { name: "Won't fix" })).not.toBeInTheDocument();
    expect(within(details).queryByRole('button', { name: /Add to plan/ })).not.toBeInTheDocument();
    expect(document.activeElement).toHaveAttribute('data-pane-title');
    expect(openCount()).toBe(before - 1);
    const list = screen.getByRole('table', { name: 'Problems' });
    await waitFor(() => expect(list.querySelector('tr[data-problem-id="101"]')).not.toBeInTheDocument());
  });

  it('lists the marked problems under their own status and opens one again', async () => {
    const user = userEvent.setup();
    const problem = db.problems.find((p) => p.id === 109)!;
    renderApp('/projects/1/problems/109?status=WONT_FIX', { as: LEAD });
    const details = await pane(problem.title);
    expect(
      within(details).getByText('The clinic has 6 vets, so the whole list stays small.'),
    ).toBeInTheDocument();
    await user.click(within(details).getByRole('button', { name: 'Reopen' }));
    const dialog = screen.getByRole('dialog', { name: 'Reopen this problem?' });
    expect(within(dialog).getByText(C.C08.text)).toBeInTheDocument();
    await user.click(within(dialog).getByRole('button', { name: 'Reopen' }));

    expect(await screen.findByText(S.S12)).toBeInTheDocument();
    expect(problem.status).toBe('OPEN');
    expect(within(details).getByRole('button', { name: "Won't fix" })).toBeInTheDocument();
  });

  it('shows the reason to a developer, without the buttons', async () => {
    renderApp('/projects/1/problems/109', { as: 'developer@example.org' });
    const details = await pane(db.problems.find((p) => p.id === 109)!.title);
    expect(within(details).getByRole('region', { name: "Won't fix" })).toBeInTheDocument();
    expect(within(details).queryByRole('button', { name: 'Reopen' })).not.toBeInTheDocument();
  });

  it('keeps the dialog and its text when the mark is not saved', async () => {
    const user = userEvent.setup();
    server.use(
      http.put('*/api/v1/problems/:problemId/wont-fix', () =>
        HttpResponse.json({ status: 500, code: 'INTERNAL', reference: '7F3A-21C9' }, { status: 500 }),
      ),
    );
    renderApp('/projects/1/problems/101', { as: LEAD });
    const details = await pane(db.problems.find((p) => p.id === 101)!.title);
    await user.click(within(details).getByRole('button', { name: "Won't fix" }));
    const dialog = screen.getByRole('dialog');
    await user.type(within(dialog).getByRole('textbox', { name: /Reason/ }), REASON);
    await user.click(within(dialog).getByRole('button', { name: "Won't fix" }));
    expect(await screen.findByText(ERR.ERR19('7F3A-21C9'))).toBeInTheDocument();
    expect(within(dialog).getByRole('textbox', { name: /Reason/ })).toHaveValue(REASON);
  });
});
