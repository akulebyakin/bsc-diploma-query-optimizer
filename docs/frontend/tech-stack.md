# Tech stack and why

Versions are pinned exactly in `qopt-web/package.json` (`npm ci` installs the lock file). All libraries have
permissive licences (MIT, ISC, Apache-2.0, SIL OFL for the fonts), as ADR 0007 requires.

| Area | Choice (version) | Why | Not chosen and why |
|---|---|---|---|
| UI library | React 18.3.1 | The Front-end criterion asks for React 18+; largest ecosystem for testing and accessibility tools; 18 rather than 19 keeps every library below on its tested major line. | Vue, Svelte: not asked for; fewer examples for the libraries below |
| Language | TypeScript 5.9, `strict` + `noUncheckedIndexedAccess` | Types from the API contract reach every component; mistakes like a missing field of a verdict fail the build, not the demo | JavaScript with JSDoc: weaker checks |
| Build | Vite 6.4 | Fast development server, Rollup production build with route chunks, environment files for mock and real API | Create React App (unmaintained), webpack (slower, more configuration) |
| Routing | React Router 7.18 (`createBrowserRouter`, `lazy`) | Lazy routes per page out of the box, nested routes for the problem pane, search params for filters. Version 7 because 6.x has open advisories (open redirect, GHSA-wrjc-x8rr-h8h6) that `npm audit` reported | TanStack Router: newer, fewer examples and integrations |
| Server state | TanStack Query 5.108 | Caching per resource, request cancellation, polling for SCR-04 and SCR-08 (`refetchInterval`), one place for global error handling (QueryCache/MutationCache) | Redux Toolkit Query: needs Redux; hand-written `useEffect` fetching: no cache, no cancellation |
| Global client state | Zustand 5.1 | Four tiny stores (user, theme, toasts, connection) without providers or boilerplate; readable outside React (the error bridge) | Redux Toolkit: heavy for four values; React Context: rerenders every consumer |
| Forms | React Hook Form 7.92 + Zod 4.6 + @hookform/resolvers 5 | Uncontrolled inputs (few rerenders), validation on blur and submit as the spec asks, schemas tested without React, message texts from the catalogue. Zod 4 because 3.x has a high advisory (GHSA-mrhx-c7xc-m3w5) | Formik: unmaintained; Yup: weaker TypeScript inference |
| Styling | CSS Modules + CSS variables from the Figma tokens | Tokens are the Figma variables one to one, so Light and Dark switch by attribute; scoped class names; no runtime cost | Tailwind (a second naming system next to the Figma tokens), CSS-in-JS (runtime cost) |
| Components | Own kit (`src/shared/ui`) | The specification defines one Chip, one Banner, four buttons, exact states and sizes (6.5, 6.6); a library would need overriding everywhere | MUI, Ant Design: different visual language, large bundles |
| Charts | Recharts 2.15 for the run chart, plain SVG for the certainty chart | Recharts is declarative React, small API, works with CSS variables; the certainty chart is a single interval on an axis, simpler as SVG | Chart.js (canvas, harder for accessibility), D3 (low level), ECharts (large) |
| Icons | Lucide sprite (ISC) | The same icons as Figma (spec 6.4), one cached file | Icon fonts: worse accessibility |
| Mock API | MSW 2.15 | Intercepts `fetch` at the network level in the browser and in Node, so the same handlers serve development, unit tests, e2e tests and the static demo, and the client code is the production code | json-server (separate process, no rules), hand-written fakes in components |
| Contract types | openapi-typescript 7.13 | Generates types from `openapi.yaml` without runtime code; also validates the contract | Writing types by hand: drift |
| Unit tests | Vitest 3.2 + Testing Library 16 + jsdom 26 | Same transform as Vite, fast; Testing Library tests what the user sees (labels, roles, texts) | Jest: second transform setup |
| End-to-end tests | Playwright 1.65 + @axe-core/playwright 4.14 | Real Chromium, auto-waiting, traces; axe runs WCAG 2.2 checks in Light and Dark | Cypress: slower, no multi-tab |
| Lint and format | ESLint 9 (typescript-eslint strict type-checked, jsx-a11y, react-hooks, layer import rules), Prettier 3 | Catches unsafe types, missing hook dependencies, accessibility mistakes, imports that break the layer order | - |
| Performance | rollup-plugin-visualizer 5, Lighthouse 12.8 with puppeteer-core | Treemap of the bundle; Lighthouse user flow that signs in and audits signed-in pages | Lighthouse CI server: more infrastructure than needed |
| Fonts | Geist and Geist Mono (SIL OFL), self-hosted | Spec 6.3; no requests to external font services | Google Fonts CDN: privacy and offline use |
