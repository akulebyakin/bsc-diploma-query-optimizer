import { screen, waitFor } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import { describe, expect, it } from 'vitest';
import type { CodePlace as Place } from '@/shared/api';
import { server } from '@/mocks/server';
import { renderWithProviders, signInAs } from '@/test/render';
import { CodePlace } from './CodePlace';

const place = '*/api/v1/problems/:id/code-place';
const URL = 'https://github.com/example/petclinic/blob/ba5e/OwnerController.java';

function show(answer: Place) {
  signInAs('developer@example.org');
  server.use(http.get(place, () => HttpResponse.json(answer)));
  renderWithProviders(<CodePlace problemId={101} frames={['OwnerController.showOwner()']} />);
}

describe('CodePlace (ADR 0106)', () => {
  it('links the recorded line in a new tab', async () => {
    show({ line: 42, url: `${URL}#L42`, target: 'LINE' });
    const link = await screen.findByRole('link', { name: 'Open in GitHub' });
    expect(link).toHaveAttribute('href', `${URL}#L42`);
    expect(link).toHaveAttribute('target', '_blank');
    expect(screen.getByText('Line 42')).toBeInTheDocument();
  });

  it('says that the line is an old one when the code has moved', async () => {
    show({ line: 42, url: `${URL}#L3`, target: 'METHOD' });
    expect(await screen.findByRole('link', { name: 'Open in GitHub' })).toBeInTheDocument();
    expect(screen.getByText('Line 42 when recorded')).toBeInTheDocument();
  });

  it('names a link that opens only the file', async () => {
    show({ line: 42, url: URL, target: 'FILE' });
    expect(await screen.findByRole('link', { name: 'Open file in GitHub' })).toBeInTheDocument();
  });

  it('only copies without a found place', async () => {
    show({ line: 42, url: null });
    expect(await screen.findByText('Line 42')).toBeInTheDocument();
    expect(screen.queryByRole('link')).toBeNull();
    expect(screen.getByRole('button', { name: 'Copy place in code' })).toBeInTheDocument();
  });

  it('keeps the place when the call fails', async () => {
    signInAs('developer@example.org');
    let asked = 0;
    server.use(
      http.get(place, () => {
        asked++;
        return new HttpResponse(null, { status: 500 });
      }),
    );
    renderWithProviders(<CodePlace problemId={101} frames={['OwnerController.showOwner()']} />);
    await waitFor(() => expect(asked).toBeGreaterThan(0));
    expect(screen.queryByRole('link')).toBeNull();
    expect(screen.getByRole('button', { name: 'Copy place in code' })).toBeInTheDocument();
  });
});
