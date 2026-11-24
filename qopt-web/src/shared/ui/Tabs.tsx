import { useRef, type KeyboardEvent } from 'react';
import { NavLink } from 'react-router';
import styles from './Tabs.module.css';

interface TabsProps {
  label: string;
  tabs: { to: string; label: string }[];
}

/** Tabs that change the URL; Left and Right arrows move between them (6.5). */
export function Tabs({ label, tabs }: TabsProps) {
  const list = useRef<HTMLDivElement>(null);
  function onKeyDown(event: KeyboardEvent<HTMLAnchorElement>) {
    if (event.key !== 'ArrowRight' && event.key !== 'ArrowLeft') return;
    const links = Array.from(list.current?.querySelectorAll<HTMLAnchorElement>('a') ?? []);
    const index = links.indexOf(event.currentTarget);
    const nextIndex = (index + (event.key === 'ArrowRight' ? 1 : -1) + links.length) % links.length;
    links[nextIndex]?.focus();
    event.preventDefault();
  }
  return (
    <nav aria-label={label}>
      <div ref={list} className={styles.tabs}>
        {tabs.map((t) => (
          <NavLink key={t.to} to={t.to} className={styles.tab} end onKeyDown={onKeyDown}>
            {t.label}
          </NavLink>
        ))}
      </div>
    </nav>
  );
}
