import { useEffect, type RefObject } from 'react';
import { useDisplayStore } from '@/shared/lib/display';

/** The glow is drawn for a 1440 x 900 page; the idle path scales with the real page size. */
const BASE_W = 1440;
const BASE_H = 900;
/** How long the glow keeps following a mouse that stopped moving, before it wanders again. */
const FOLLOW_MS = 3000;
/** Easing towards the target per frame: slow while following the mouse, slower while wandering. */
const FOLLOW_K = 0.022;
const IDLE_K = 0.008;
/** The second, green glow trails the first one with this offset and easing. */
const TRAIL = { dx: 110, dy: 50, k: 0.012 };
/** Where the second glow sits when nothing moves (relative to the first one). */
const REST_OFFSET = { dx: 100, dy: 30 };

export interface GlowRefs {
  root: RefObject<HTMLElement | null>;
  orb: RefObject<HTMLElement | null>;
  orb2: RefObject<HTMLElement | null>;
  reveal: RefObject<HTMLElement | null>;
}

interface Point {
  x: number;
  y: number;
}

function place(el: HTMLElement | null, p: Point, w: number, h: number) {
  if (el) el.style.transform = `translate(${p.x - w / 2}px, ${p.y - h / 2}px) translate(-50%, -50%)`;
}

function mask(el: HTMLElement | null, p: Point) {
  if (!el) return;
  const m = `radial-gradient(300px 230px at ${p.x.toFixed(1)}px ${p.y.toFixed(1)}px, #000 0%, rgba(0, 0, 0, 0.55) 45%, transparent 100%)`;
  el.style.maskImage = m;
}

/**
 * Light that wanders over the sign-in page and slowly follows the mouse (sign-in mockup "Glow", ADR 0059). Where it
 * falls, it reveals the grid and the SQL drawn in the page colour. A touch, pen or no pointer never steers it: on a
 * phone or tablet it only wanders. With reduced motion (system setting or the display setting) it stays still in the
 * middle of the page. Only transforms and the mask change per frame, so the page is not laid out again.
 */
export function useWanderingGlow({ root, orb, orb2, reveal }: GlowRefs): void {
  const motion = useDisplayStore((s) => s.motion);

  useEffect(() => {
    const page = root.current;
    if (!page) return;
    const media = window.matchMedia('(prefers-reduced-motion: reduce)');
    let raf = 0;
    let pointer: Point | null = null;
    let lastMove = 0;
    let p1: Point = { x: 0, y: 0 };
    let p2: Point = { x: 0, y: 0 };
    const t0 = performance.now();

    const size = () => ({ w: page.clientWidth, h: page.clientHeight });
    const rest = () => {
      const { w, h } = size();
      p1 = { x: w / 2, y: h / 2 };
      p2 = { x: w / 2 + REST_OFFSET.dx, y: h / 2 + REST_OFFSET.dy };
      place(orb.current, p1, w, h);
      place(orb2.current, p2, w, h);
      mask(reveal.current, p1);
    };

    const tick = (now: number) => {
      const { w, h } = size();
      const t = (now - t0) / 1000;
      const sx = w / BASE_W;
      const sy = h / BASE_H;
      const idle = {
        x: w / 2 + Math.sin(t * 0.09) * 470 * sx + Math.sin(t * 0.21) * 90 * sx,
        y: h / 2 + Math.cos(t * 0.07) * 250 * sy + Math.sin(t * 0.17) * 60 * sy,
      };
      const follow = pointer !== null && now - lastMove < FOLLOW_MS;
      const target = follow && pointer ? pointer : idle;
      const k = follow ? FOLLOW_K : IDLE_K;
      p1 = { x: p1.x + (target.x - p1.x) * k, y: p1.y + (target.y - p1.y) * k };
      p2 = {
        x: p2.x + (p1.x + TRAIL.dx - p2.x) * TRAIL.k,
        y: p2.y + (p1.y + TRAIL.dy - p2.y) * TRAIL.k,
      };
      place(orb.current, p1, w, h);
      place(orb2.current, p2, w, h);
      mask(reveal.current, p1);
      raf = requestAnimationFrame(tick);
    };

    const onMove = (e: PointerEvent) => {
      if (e.pointerType !== 'mouse') return;
      const r = page.getBoundingClientRect();
      pointer = { x: e.clientX - r.left, y: e.clientY - r.top };
      lastMove = performance.now();
    };
    const onLeave = () => {
      pointer = null;
    };

    const reduced = () =>
      motion === 'reduce' || (media.matches && document.documentElement.dataset.motion !== 'full');
    const start = () => {
      cancelAnimationFrame(raf);
      raf = 0;
      rest();
      if (!reduced()) raf = requestAnimationFrame(tick);
    };
    const onResize = () => {
      if (raf === 0) rest();
    };

    start();
    media.addEventListener('change', start);
    window.addEventListener('resize', onResize);
    page.addEventListener('pointermove', onMove);
    page.addEventListener('pointerleave', onLeave);
    return () => {
      cancelAnimationFrame(raf);
      media.removeEventListener('change', start);
      window.removeEventListener('resize', onResize);
      page.removeEventListener('pointermove', onMove);
      page.removeEventListener('pointerleave', onLeave);
    };
  }, [root, orb, orb2, reveal, motion]);
}
