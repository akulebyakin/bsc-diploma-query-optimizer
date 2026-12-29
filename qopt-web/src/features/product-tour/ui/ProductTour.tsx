import { useCallback, useEffect, useId, useLayoutEffect, useRef, useState } from 'react';
import { homeProject, useProjectId, useProjects } from '@/entities/project';
import { can, useCurrentUser } from '@/entities/session';
import { Button, ButtonLink } from '@/shared/ui';
import { placeCard, type Box } from '../model/placement';
import { tourSteps, type TourTarget } from '../model/steps';
import { hasSeenTour, markTourSeen, useTourStore } from '../model/store';
import styles from './ProductTour.module.css';

/** The visible element marked with `data-tour`: the sidebar, rail, top bar and tab bar each carry their own. */
function findTarget(target: TourTarget | undefined): HTMLElement | null {
  if (!target) return null;
  const all = document.querySelectorAll<HTMLElement>(`[data-tour="${target}"]`);
  for (const element of all) {
    const rect = element.getBoundingClientRect();
    if (rect.width > 0 && rect.height > 0) return element;
  }
  return null;
}

const toBox = (rect: DOMRect): Box => ({
  top: rect.top,
  left: rect.left,
  width: rect.width,
  height: rect.height,
});

/**
 * First-visit tour (ADR 0057): opens by itself the first time a user signs in on this browser, highlights each
 * section of the navigation in turn and ends with how to connect an application. A modal <dialog> over the whole
 * screen keeps focus inside and makes the page inert; Esc or "Skip tour" closes it, the account menu reopens it.
 */
export function ProductTour({ autoStart }: { autoStart: boolean }) {
  const user = useCurrentUser();
  const routeProject = useProjectId();
  const { open, step, start, go, close } = useTourStore();
  const home = Number.isFinite(routeProject) ? routeProject : homeProject(user?.lastProjectId);
  const { data: projects } = useProjects();
  // On the list of projects none was opened yet, but there may be one to connect.
  const projectId = home ?? projects?.[0]?.id ?? null;
  const steps = tourSteps({ projectId, isAdmin: can(user, 'administer') });
  const current = steps[Math.min(step, steps.length - 1)];
  const last = step >= steps.length - 1;

  const dialog = useRef<HTMLDialogElement>(null);
  const card = useRef<HTMLDivElement>(null);
  const heading = useRef<HTMLHeadingElement>(null);
  const returnTo = useRef<Element | null>(null);
  const titleId = useId();
  const textId = useId();
  const [target, setTarget] = useState<Box | null>(null);
  const [position, setPosition] = useState<{ top: number; left: number } | null>(null);

  // Opens once per user and browser; on a watch the screen is too small for it (I-11 asks for a bigger one).
  const userId = user?.id;
  useEffect(() => {
    if (!autoStart || userId === undefined || hasSeenTour(userId)) return undefined;
    const timer = window.setTimeout(start, 400);
    return () => window.clearTimeout(timer);
  }, [autoStart, userId, start]);

  const finish = useCallback(() => {
    if (userId !== undefined) markTourSeen(userId);
    close();
  }, [userId, close]);

  // A layout effect declared before the measuring one: the card has a size only once the dialog is shown.
  useLayoutEffect(() => {
    const element = dialog.current;
    if (!element) return;
    if (open && !element.open) {
      returnTo.current = document.activeElement;
      if (typeof element.showModal === 'function') element.showModal();
      else element.setAttribute('open', '');
    } else if (!open && element.open) {
      if (typeof element.close === 'function') element.close();
      else element.removeAttribute('open');
      if (returnTo.current instanceof HTMLElement) returnTo.current.focus();
    }
  }, [open]);

  // Measures the highlighted element and puts the card next to it; again when the window resizes or scrolls.
  const measure = useCallback(() => {
    const element = findTarget(current?.target);
    const box = element ? toBox(element.getBoundingClientRect()) : null;
    setTarget(box);
    // offsetWidth/offsetHeight: the size without the entrance animation's scale.
    setPosition(
      placeCard(
        box,
        { width: card.current?.offsetWidth ?? 0, height: card.current?.offsetHeight ?? 0 },
        { width: window.innerWidth, height: window.innerHeight },
      ),
    );
  }, [current?.target]);

  useLayoutEffect(() => {
    if (!open) return undefined;
    findTarget(current?.target)?.scrollIntoView({ block: 'nearest', inline: 'nearest' });
    measure();
    window.addEventListener('resize', measure);
    window.addEventListener('scroll', measure, true);
    // The card changes size with the step text and when the web font arrives.
    const observer = typeof ResizeObserver === 'function' ? new ResizeObserver(() => measure()) : null;
    if (card.current) observer?.observe(card.current);
    return () => {
      observer?.disconnect();
      window.removeEventListener('resize', measure);
      window.removeEventListener('scroll', measure, true);
    };
  }, [open, step, measure, current?.target]);

  // The title takes focus on every step, so a screen reader reads the new step (like a page title, 6.5).
  useEffect(() => {
    if (open) heading.current?.focus();
  }, [open, step]);

  const next = () => (last ? finish() : go(step + 1));
  const back = () => go(Math.max(0, step - 1));

  return (
    <dialog
      ref={dialog}
      className={styles.tour}
      aria-labelledby={titleId}
      aria-describedby={textId}
      data-product-tour=""
      onCancel={(event) => {
        event.preventDefault();
        finish();
      }}
      onKeyDown={(event) => {
        if (event.key === 'Escape') {
          event.preventDefault();
          event.stopPropagation();
          finish();
        } else if (event.key === 'ArrowRight' && !(event.target instanceof HTMLAnchorElement)) {
          event.preventDefault();
          next();
        } else if (event.key === 'ArrowLeft') {
          event.preventDefault();
          back();
        }
      }}
    >
      {open && current ? (
        <>
          {target ? (
            <div
              className={styles.spotlight}
              aria-hidden="true"
              style={{
                top: target.top - 4,
                left: target.left - 4,
                width: target.width + 8,
                height: target.height + 8,
              }}
            />
          ) : (
            <div className={styles.scrim} aria-hidden="true" />
          )}
          <div
            ref={card}
            className={styles.card}
            data-placed={target ? 'target' : 'center'}
            style={position ? { top: position.top, left: position.left } : { visibility: 'hidden' }}
          >
            <p className={styles.counter}>
              Step {step + 1} of {steps.length}
            </p>
            <h2 id={titleId} ref={heading} className={styles.title} tabIndex={-1}>
              {current.title}
            </h2>
            <div id={textId} className={styles.text}>
              <p>{current.text}</p>
              {current.points ? (
                <ol className={styles.points}>
                  {current.points.map((point) => (
                    <li key={point}>{point}</li>
                  ))}
                </ol>
              ) : null}
            </div>
            {current.action ? (
              // The person chose to do it now: the page opens and the tour ends; the account menu starts it again.
              <ButtonLink to={current.action.to} variant="secondary" icon="chevron-right" onClick={finish}>
                {current.action.label}
              </ButtonLink>
            ) : null}
            <div className={styles.footer}>
              {!last ? (
                <Button variant="ghost" className={styles.skip} onClick={finish}>
                  Skip tour
                </Button>
              ) : null}
              {step > 0 ? <Button onClick={back}>Back</Button> : null}
              <Button variant="primary" onClick={next}>
                {last ? 'Finish' : step === 0 ? 'Start the tour' : 'Next'}
              </Button>
            </div>
          </div>
        </>
      ) : null}
    </dialog>
  );
}
