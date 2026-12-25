import { useEffect, useMemo, useRef, useState } from 'react';
import { Link, useParams } from 'react-router';
import { useProblems, useProblemTypes } from '@/entities/problem';
import { homeProject } from '@/entities/project';
import { useCurrentUser } from '@/entities/session';
import { AskAiButton, AssistantPanel, useAssistantAvailable } from '@/features/ask-assistant';
import type { ProblemType, ProblemTypeInfo } from '@/shared/api';
import { paths } from '@/shared/config/routes';
import { cx } from '@/shared/lib/cx';
import { useDevice } from '@/shared/lib/device';
import { useDelayedFlag } from '@/shared/lib/hooks';
import { announce, Icon, InlineError, PageHeader, SegmentedControl, SkeletonRows } from '@/shared/ui';
import { NotFoundMessage } from '@/widgets/system-message';
import { ProblemTypeDescription } from './ProblemTypeDescription';
import { TypeIcon } from './TypeIcon';
import { useNewTypes } from './useNewTypes';
import styles from './ProblemTypesPage.module.css';

const INFO = 'Everything the platform can find. A new check appears here by itself.';

/** From this window width the list, the description and the assistant fit side by side next to the sidebar. */
const THREE_COLUMNS = 1240;

type Shown = 'all' | 'found';

/**
 * Problem types: everything the platform can find, explained (ADR 0084). The list comes from the server, so a new check
 * is here as soon as it is released. Guests see it too; the counts of the project and the assistant need a sign-in. A
 * phone shows the list and the description as two screens.
 */
export function ProblemTypesPage() {
  const { type: requested } = useParams();
  const device = useDevice();
  const phone = device.navigation === 'tab-bar' || device.navigation === 'icon-row';
  const user = useCurrentUser();
  const projectId = user ? homeProject(user.lastProjectId) : null;
  const types = useProblemTypes();
  const problems = useProblems(projectId ?? 0, '24h', projectId !== null);
  const skeleton = useDelayedFlag(types.isPending);
  const { fresh, markSeen } = useNewTypes(types.data);
  const [q, setQ] = useState('');
  const [shown, setShown] = useState<Shown>('all');

  const open = useMemo(() => {
    const counts = new Map<ProblemType, number>();
    for (const p of problems.data?.items ?? [])
      if (p.status === 'OPEN') counts.set(p.type, (counts.get(p.type) ?? 0) + 1);
    return counts;
  }, [problems.data]);
  const all = types.data ?? [];
  const found = all.filter((t) => open.has(t.type)).length;
  const text = q.trim().toLowerCase();
  const visible = all.filter(
    (t) => (shown === 'all' || open.has(t.type)) && `${t.name} ${t.description}`.toLowerCase().includes(text),
  );

  // Without a type in the address the desktop opens the newest check, else the first one; the phone shows the list.
  const selected = requested
    ? all.find((t) => t.type === requested)
    : phone
      ? undefined
      : (all.find((t) => fresh.has(t.type)) ?? all[0]);
  const selectedType = selected?.type;
  useEffect(() => {
    if (selectedType) markSeen(selectedType);
  }, [selectedType, markSeen]);

  const title = requested && selected ? selected.name : 'Problem types';
  useEffect(() => {
    document.title = `${title} - Query Optimizer`;
  }, [title]);

  // On a phone the list and the description replace each other, so focus follows to the title of the new screen.
  const screen = phone ? (requested ?? '') : null;
  const previousScreen = useRef(screen);
  useEffect(() => {
    if (screen !== null && previousScreen.current !== null && previousScreen.current !== screen) {
      window.scrollTo({ top: 0 });
      document.querySelector<HTMLElement>('main [data-page-title]')?.focus({ preventScroll: true });
    }
    previousScreen.current = screen;
  }, [screen]);

  // The number of rows is announced after a search or a switch, not on load (4.1.3).
  const filterKey = `${shown}|${text}`;
  const announced = useRef(filterKey);
  useEffect(() => {
    if (announced.current === filterKey) return;
    announced.current = filterKey;
    announce(`${visible.length} ${visible.length === 1 ? 'problem type' : 'problem types'} shown.`);
  }, [filterKey, visible.length]);

  const assistant = useAssistantAvailable();
  const askable = assistant.available && projectId !== null;
  const [asking, setAsking] = useState(false);
  /** The type "Ask AI" was pressed for: only there the assistant starts to explain without another click. */
  const [askedFor, setAskedFor] = useState<ProblemType | null>(null);
  const askButton = useRef<HTMLButtonElement>(null);
  const returnFocus = useRef(false);
  useEffect(() => {
    if (!asking && returnFocus.current) {
      returnFocus.current = false;
      askButton.current?.focus();
    }
  }, [asking]);

  if (types.isError && !types.data)
    return (
      <>
        <PageHeader title="Problem types" />
        <InlineError noun="problem types" onRetry={() => void types.refetch()} retrying={types.isFetching} />
      </>
    );
  if (!types.data)
    return (
      <>
        <PageHeader title="Problem types" />
        {skeleton ? <SkeletonRows rows={6} label="Loading problem types" /> : null}
      </>
    );
  if (requested && !selected) return <NotFoundMessage />;

  const list = (
    <TypeList
      types={visible}
      open={open}
      fresh={fresh}
      selected={selectedType}
      phone={phone}
      q={q}
      onSearch={setQ}
    />
  );
  const sheet = device.width < THREE_COLUMNS;
  const askAi =
    askable && selected && (!asking || sheet) ? (
      <AskAiButton
        ref={askButton}
        block={phone}
        onClick={() => {
          setAskedFor(selected.type);
          setAsking(true);
        }}
      />
    ) : null;
  const panel =
    askable && selected && asking ? (
      <AssistantPanel
        key={selected.type}
        layout="side"
        sheet={sheet}
        projectId={projectId}
        problemType={selected.type}
        maxLength={assistant.maxLength}
        begin={askedFor === selected.type ? 'explain' : 'empty'}
        takeFocus={askedFor === selected.type}
        onClose={() => {
          returnFocus.current = true;
          setAsking(false);
        }}
      />
    ) : null;
  const description = selected ? (
    <ProblemTypeDescription
      type={selected}
      open={open.get(selected.type) ?? 0}
      problemsHref={projectId === null ? undefined : `${paths.problems(projectId)}?type=${selected.type}`}
      action={phone ? undefined : askAi}
      page={phone}
    />
  ) : null;

  if (phone)
    return selected ? (
      <div className={styles.screen}>
        <Link to={paths.problemTypes} className={styles.back}>
          <Icon name="chevron-left" />
          Problem types
        </Link>
        {description}
        {askAi ? (
          <div className={styles.askBar} data-action="">
            {askAi}
          </div>
        ) : null}
        {panel}
      </div>
    ) : (
      <div className={styles.screen}>
        {projectId === null ? null : (
          <Link to={paths.problems(projectId)} className={styles.back}>
            <Icon name="chevron-left" />
            Problems
          </Link>
        )}
        <PageHeader title="Problem types" subtitle={all.length} info={INFO} />
        {list}
      </div>
    );

  return (
    <>
      <PageHeader
        title="Problem types"
        info={INFO}
        actions={
          projectId === null ? undefined : (
            <SegmentedControl<Shown>
              legend="Show"
              name="problem-types-shown"
              hideLegend
              value={shown}
              options={[
                { value: 'all', label: `All ${all.length}` },
                { value: 'found', label: `Found in this project ${found}` },
              ]}
              onChange={setShown}
            />
          )
        }
      />
      <div className={styles.columns}>
        {list}
        {description}
        {panel && !sheet ? <div className={cx(styles.card, styles.assistant)}>{panel}</div> : panel}
      </div>
    </>
  );
}

interface TypeListProps {
  types: ProblemTypeInfo[];
  open: ReadonlyMap<ProblemType, number>;
  fresh: ReadonlySet<ProblemType>;
  selected: ProblemType | undefined;
  phone: boolean;
  q: string;
  onSearch: (q: string) => void;
}

/** Search and the types under the names of their groups, in the order of the server. */
function TypeList({ types, open, fresh, selected, phone, q, onSearch }: TypeListProps) {
  const groups = [...new Set(types.map((t) => t.group))];
  const search = (
    <label className={styles.search}>
      <Icon name="search" />
      <span className="visually-hidden">Search problem types</span>
      <input type="search" placeholder="Search" value={q} onChange={(e) => onSearch(e.target.value)} />
    </label>
  );
  return (
    <>
      {phone ? search : null}
      <nav className={cx(styles.card, styles.list)} aria-label="Problem types">
        {phone ? null : search}
        {groups.map((group) => (
          <section key={group} className={styles.group}>
            <h2 className={styles.groupName}>{group}</h2>
            <ul>
              {types
                .filter((t) => t.group === group)
                .map((t) => (
                  <li key={t.type}>
                    <Link
                      to={paths.problemType(t.type)}
                      replace={!phone}
                      className={styles.row}
                      aria-current={!phone && t.type === selected ? 'true' : undefined}
                    >
                      <TypeIcon type={t.type} />
                      <span className={styles.name}>{t.name}</span>
                      {fresh.has(t.type) ? <span className={styles.new}>New</span> : null}
                      {open.has(t.type) ? (
                        <span className={styles.count}>
                          {open.get(t.type)}
                          <span className="visually-hidden"> open in this project</span>
                        </span>
                      ) : null}
                      {phone ? <Icon name="chevron-right" className={styles.chevron} /> : null}
                    </Link>
                  </li>
                ))}
            </ul>
          </section>
        ))}
        {types.length === 0 ? <p className={styles.nothing}>Nothing found.</p> : null}
      </nav>
    </>
  );
}
