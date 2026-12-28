import { Blob as NodeBlob, File as NodeFile } from 'node:buffer';
import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { db } from '@/mocks/db';
import { server } from '@/mocks/server';
import { E, ERR, I, S, V } from '@/shared/config/messages';
import { renderApp } from '@/test/render';

const snapshotsUrl = '*/api/v1/projects/:projectId/snapshots';
const uploadsUrl = '*/api/v1/projects/:projectId/snapshot-uploads';
const page = (projectId: number) => `/projects/${projectId}/settings/database-copies`;
const PART = 8 * 1024 ** 2;

// The fetch of Node sends only its own Blob as bytes; the one of jsdom would become the text "[object Blob]".
afterEach(() => {
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

function dump(name: string, size = 100, content = 'PGDMP') {
  const bytes = new Uint8Array(size);
  bytes.set(new TextEncoder().encode(content));
  return new NodeFile([bytes], name, { lastModified: 1 }) as unknown as File;
}

/** What the browser reports for a file whose content the test does not need. */
const huge = (name: string, size: number) => Object.defineProperty(dump(name), 'size', { value: size });

async function choose(file: File) {
  vi.stubGlobal('Blob', NodeBlob);
  fireEvent.change(await screen.findByLabelText('Database copy file'), { target: { files: [file] } });
}

describe('Database copies (SCR-12)', () => {
  it('lists the copies without actions for a role that may not add one', async () => {
    renderApp(page(1), { as: 'developer@example.org' });
    const table = await screen.findByRole('table', { name: 'Database copies' });
    expect(within(table).getByText('petclinic-copy.dump')).toBeInTheDocument();
    expect(within(table).getByText('819 MB')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Upload|Delete|Copy/ })).not.toBeInTheDocument();
    expect(screen.queryByText('/srv/qopt/snapshots')).not.toBeInTheDocument();
  });

  it('says whom to ask when there is no copy and the role may not add one', async () => {
    renderApp(page(2), { as: 'developer@example.org' });
    expect(await screen.findByRole('heading', { name: E.E08 })).toBeInTheDocument();
    expect(screen.getByText('Ask an administrator or a DBA to upload one.')).toBeInTheDocument();
  });

  it.each(['dba@example.org', 'admin@example.org'])('lets %s upload a copy in parts', async (as) => {
    const offsets: (string | null)[] = [];
    server.events.on('request:start', ({ request }) => {
      if (request.method === 'PUT') offsets.push(new URL(request.url).searchParams.get('offset'));
    });
    renderApp(page(2), { as });
    expect(await screen.findByText('Drop a database copy here')).toBeInTheDocument();
    const zone = screen.getByText('Drop a database copy here').parentElement!;
    await userEvent.setup().click(within(zone).getByRole('button', { name: 'More information' }));
    expect(screen.getByText(/A file up to 2 GB/)).toBeInTheDocument();
    await choose(dump('visits.dump', PART + 5));
    const cell = await screen.findByRole('cell', { name: 'visits.dump' });
    expect(cell).toBeInTheDocument();
    expect(screen.getAllByText(S.S08).length).toBeGreaterThan(0);
    expect(offsets).toEqual(['0', String(PART)]);
    expect(db.snapshots[2]).toMatchObject([{ sizeBytes: PART + 5, uploaded: true }]);
    server.events.removeAllListeners();
  });

  it('takes a file dropped on the page', async () => {
    renderApp(page(2), { as: 'dba@example.org' });
    vi.stubGlobal('Blob', NodeBlob);
    const zone = (await screen.findByText('Drop a database copy here')).parentElement!.parentElement!;
    fireEvent.drop(zone, { dataTransfer: { files: [dump('dropped.dump')] } });
    expect(await screen.findByRole('cell', { name: 'dropped.dump' })).toBeInTheDocument();
  });

  it('continues an interrupted upload with the same file', async () => {
    let broken = true;
    server.use(
      http.put(`${uploadsUrl}/:uploadId`, ({ request }) =>
        broken && !request.url.endsWith('offset=0') ? HttpResponse.error() : undefined,
      ),
    );
    // no waiting between the attempts
    const setTimeout = window.setTimeout.bind(window);
    vi.spyOn(window, 'setTimeout').mockImplementation(((run: () => void, ms = 0) =>
      setTimeout(run, ms >= 1000 && ms !== 4000 ? 0 : ms)) as typeof window.setTimeout);
    renderApp(page(2), { as: 'dba@example.org' });
    const file = dump('visits.dump', PART + 5);
    await choose(file);
    expect(await screen.findByText('Upload interrupted.')).toBeInTheDocument();
    expect(screen.getByRole('progressbar', { name: 'Upload' })).toHaveAttribute('aria-valuenow', '99');
    broken = false;
    await choose(file);
    expect(await screen.findByRole('cell', { name: 'visits.dump' })).toBeInTheDocument();
    expect(db.uploads).toEqual([]);
  });

  it('goes on from the byte the server names', async () => {
    renderApp(page(2), { as: 'dba@example.org' });
    let answered = false;
    server.use(
      http.put(`${uploadsUrl}/:uploadId`, () => {
        if (answered) return undefined;
        answered = true;
        db.uploads[0]!.offset = 40;
        return HttpResponse.json(
          { status: 409, code: 'SNAPSHOT_UPLOAD_OFFSET', offset: 40 },
          { status: 409, headers: { 'Content-Type': 'application/problem+json' } },
        );
      }),
    );
    await choose(dump('visits.dump'));
    expect(await screen.findByRole('cell', { name: 'visits.dump' })).toBeInTheDocument();
  });

  it('cancels an upload and removes it from the server', async () => {
    const user = userEvent.setup();
    server.use(http.put(`${uploadsUrl}/:uploadId`, () => new Promise(() => undefined)));
    renderApp(page(2), { as: 'dba@example.org' });
    await choose(dump('visits.dump'));
    await waitFor(() => expect(db.uploads).toHaveLength(1));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    expect(screen.getByText('Drop a database copy here')).toBeInTheDocument();
    await waitFor(() => expect(db.uploads).toEqual([]));
  });

  it('refuses a file over the limit before sending it and names two ways out', async () => {
    renderApp(page(2), { as: 'dba@example.org' });
    await choose(huge('visits-full.dump', 6.4 * 1024 ** 3));
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('visits-full.dump is 6.4 GB, the limit is 2 GB');
    expect(within(alert).getByRole('button', { name: 'Choose another file' })).toBeInTheDocument();
    expect(screen.getByText('pg_dump -Fc --exclude-table-data=audit_log ...')).toBeInTheDocument();
    expect(screen.getByText('/srv/qopt/snapshots')).toBeInTheDocument();
    expect(db.uploads).toEqual([]);
  });

  it.each([
    ['a file of another format', dump('copy.sql', 100, 'CREATE'), V.V12],
    ['an empty file', dump('empty.dump', 0, ''), V.V12],
  ])('says why %s is refused', async (_, file, text) => {
    renderApp(page(2), { as: 'dba@example.org' });
    await choose(file);
    expect(await screen.findByRole('alert')).toHaveTextContent(text);
  });

  it.each([
    [409, 'SNAPSHOT_EXISTS', ERR.ERR14],
    [422, 'SNAPSHOT_VERSION', ERR.ERR15],
    [422, 'SNAPSHOT_NO_SPACE', ERR.ERR20],
    [422, 'SNAPSHOT_TOO_LARGE', 'the limit is 1 GB'],
  ])('shows the reason for %i %s', async (status, code, text) => {
    const limit = code === 'SNAPSHOT_TOO_LARGE' ? { maxBytes: 1024 ** 3 } : {};
    server.use(http.post(uploadsUrl, () => HttpResponse.json({ status, code, ...limit }, { status })));
    renderApp(page(2), { as: 'dba@example.org' });
    await choose(dump('visits.dump'));
    expect(await screen.findByRole('alert')).toHaveTextContent(text);
  });

  it('adds a file found in the server folder', async () => {
    const user = userEvent.setup();
    renderApp(page(1), { as: 'admin@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Add visits-copy.dump' }));
    expect(await screen.findByRole('cell', { name: 'visits-copy.dump' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Add visits-copy.dump' })).not.toBeInTheDocument();
  });

  it('says so when the file has left the server folder', async () => {
    const user = userEvent.setup();
    server.use(
      http.post(snapshotsUrl, () =>
        HttpResponse.json({ status: 422, code: 'SNAPSHOT_NOT_IN_FOLDER' }, { status: 422 }),
      ),
    );
    renderApp(page(1), { as: 'dba@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Add visits-copy.dump' }));
    expect(await screen.findByRole('alert')).toHaveTextContent(V.V16('visits-copy.dump'));
  });

  it('shows the command for PostgreSQL and for Docker', async () => {
    const user = userEvent.setup();
    renderApp(page(2), { as: 'dba@example.org' });
    expect(await screen.findByText(/^pg_dump -Fc -h <host>/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Docker' }));
    expect(screen.getByText(/^docker exec <container> pg_dump/)).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Copy the command' }));
    expect(await navigator.clipboard.readText()).toMatch(/^docker exec/);
  });

  it('deletes a copy after a second click', async () => {
    const user = userEvent.setup();
    renderApp(page(1), { as: 'admin@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Delete petclinic-copy.dump' }));
    await user.click(screen.getByRole('button', { name: 'Cancel' }));
    await user.click(screen.getByRole('button', { name: 'Delete petclinic-copy.dump' }));
    await user.click(screen.getByRole('button', { name: 'Delete copy' }));
    expect(await screen.findByText('Drop a database copy here')).toBeInTheDocument();
    expect(db.snapshots[1]).toEqual([]);
  });

  it('keeps a copy that a verification uses', async () => {
    const user = userEvent.setup();
    server.use(
      http.delete(`${snapshotsUrl}/:snapshotId`, () =>
        HttpResponse.json({ status: 409, code: 'SNAPSHOT_IN_USE' }, { status: 409 }),
      ),
    );
    renderApp(page(1), { as: 'dba@example.org' });
    await user.click(await screen.findByRole('button', { name: 'Delete petclinic-copy.dump' }));
    await user.click(screen.getByRole('button', { name: 'Delete copy' }));
    expect(await screen.findByText(ERR.ERR21)).toBeInTheDocument();
    expect(screen.getByRole('cell', { name: 'petclinic-copy.dump' })).toBeInTheDocument();
  });

  it.each([1, 2])(
    'says that upload is off when only the server folder is set up (project %i)',
    async (id) => {
      const items = db.snapshots[id] ?? [];
      server.use(
        http.get(snapshotsUrl, () =>
          HttpResponse.json({
            items,
            folderConfigured: true,
            files: [],
            folder: { path: '/srv/dumps', files: [] },
          }),
        ),
      );
      renderApp(page(id), { as: 'dba@example.org' });
      expect(await screen.findByText(I.I20)).toBeInTheDocument();
      expect(screen.getByText('/srv/dumps')).toBeInTheDocument();
      expect(screen.queryByRole('button', { name: /Upload|Choose file/ })).not.toBeInTheDocument();
    },
  );

  it('shows I-10 when neither an upload nor the server folder is set up', async () => {
    server.use(
      http.get(snapshotsUrl, () => HttpResponse.json({ items: [], folderConfigured: false, files: [] })),
    );
    renderApp(page(2), { as: 'dba@example.org' });
    expect(await screen.findByText(I.I10)).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Choose file' })).not.toBeInTheDocument();
  });

  it('shows ERR-11 when the copies cannot be loaded', async () => {
    server.use(
      http.get(snapshotsUrl, () => HttpResponse.json({ status: 500, code: 'INTERNAL' }, { status: 500 })),
    );
    renderApp(page(1), { as: 'dba@example.org' });
    expect(await screen.findByText(ERR.ERR11('database copies'))).toBeInTheDocument();
  });
});
