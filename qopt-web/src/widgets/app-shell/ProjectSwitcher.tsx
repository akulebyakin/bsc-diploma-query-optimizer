import { useCallback, useEffect, useId, useRef, useState } from 'react';
import { Link, NavLink, useLocation } from 'react-router';
import { CONNECTION, ConnectionBadge, useProjects } from '@/entities/project';
import { paths } from '@/shared/config/routes';
import { useEscape } from '@/shared/lib/use-escape';
import { Icon } from '@/shared/ui';
import styles from './ProjectSwitcher.module.css';

/** Project switcher (3.2): switching keeps the same section; Esc closes; "All projects" opens SCR-02. */
export function ProjectSwitcher({ projectId }: { projectId: number | null }) {
  const { data: projects } = useProjects();
  const [open, setOpen] = useState(false);
  const [query, setQuery] = useState('');
  const listId = useId();
  const root = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const location = useLocation();
  const current = projects?.find((p) => p.id === projectId);
  const section = /^\/projects\/\d+\/([^/]+)/.exec(location.pathname)?.[1] ?? 'problems';

  useEffect(() => {
    if (!open) return undefined;
    const onDown = (e: MouseEvent) => {
      if (!root.current?.contains(e.target as Node)) setOpen(false);
    };
    document.addEventListener('mousedown', onDown);
    return () => document.removeEventListener('mousedown', onDown);
  }, [open]);

  useEscape(
    open,
    useCallback(() => {
      setOpen(false);
      button.current?.focus();
    }, []),
  );

  const visible = (projects ?? []).filter((p) => p.name.toLowerCase().includes(query.trim().toLowerCase()));

  return (
    <div ref={root} className={styles.switcher} data-tour="project">
      <div className={styles.box}>
        <button
          ref={button}
          type="button"
          className={styles.trigger}
          aria-expanded={open}
          aria-controls={listId}
          onClick={() => setOpen((v) => !v)}
        >
          <span className={styles.text}>
            <small>Project</small>
            <span className={styles.name}>{current?.name ?? 'Choose a project'}</span>
          </span>
          <Icon name="chevron-down" />
        </button>
        {current ? (
          <NavLink
            to={paths.live(current.id)}
            className={styles.live}
            title="Live page"
            aria-label={`${CONNECTION[current.connection].label}, open the Live page`}
          >
            <ConnectionBadge state={current.connection} />
          </NavLink>
        ) : null}
      </div>
      {open ? (
        <div id={listId} className={styles.menu}>
          {(projects?.length ?? 0) > 4 ? (
            <input
              className={styles.search}
              aria-label="Search projects"
              placeholder="Search projects"
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          ) : null}
          <ul className={styles.list}>
            {visible.map((p) => (
              <li key={p.id}>
                <Link
                  to={`/projects/${p.id}/${section}`}
                  className={styles.item}
                  aria-current={p.id === projectId ? 'true' : undefined}
                  onClick={() => setOpen(false)}
                >
                  <ConnectionBadge state={p.connection} dotOnly />
                  <span className={styles.itemName}>{p.name}</span>
                </Link>
              </li>
            ))}
          </ul>
          <Link to={paths.projects} className={styles.all} onClick={() => setOpen(false)}>
            <Icon name="folder" />
            All projects
          </Link>
        </div>
      ) : null}
    </div>
  );
}
