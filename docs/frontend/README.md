# Front-end: qopt-web (React single page application)

The user interface of the Query Optimizer Platform: a single page application in [`qopt-web/`](../../qopt-web) built
from the UX specification ([`docs/ux/ux-specification.md`](../ux/ux-specification.md)) and the Figma file
"Query Optimizer UX". It replaces the Thymeleaf and htmx pages (ADR 0011).

The platform does not serve the JSON API yet. The application talks to it only through the draft contract
[`docs/api/openapi.yaml`](../api/openapi.yaml); until the platform implements it, a mock server (Mock Service Worker)
answers the same contract in the browser with demo data of Spring PetClinic. **All numbers in the demo are example
values, not measurements.**

| Document | Content |
|---|---|
| [architecture.md](architecture.md) | Architecture approach, layers, state, routing and guards, error handling, theming, diagram |
| [user-flows.md](user-flows.md) | Scenarios SC1-SC3 as routes, navigation diagram |
| [api.md](api.md) | How the client uses the API, endpoints, request and response examples, error codes |
| [tech-stack.md](tech-stack.md) | Every library with the reason and the alternative that was not chosen |
| [lighthouse/README.md](lighthouse/README.md) | Lighthouse results, desktop and mobile; full reports next to it |
| [bundle/bundle-report.html](bundle/bundle-report.html) | Bundle treemap (open in a browser) |
| [../adaptive-ui/README.md](../adaptive-ui/README.md) | Adaptive layout: breakpoints, navigation per device class, useDevice, display settings, device tests |

## Install, run, test, build
Requirements: Node.js 20.19 or newer (tested with 22 and 26), npm 10 or newer. No backend and no database are needed.

```bash
cd qopt-web
npm ci                       # install the pinned dependencies (package-lock.json)
npx playwright install chromium   # once, for the end-to-end tests and Lighthouse
```

```bash
npm run dev                  # http://localhost:5173 with the mock API and demo data
```

```bash
npm run verify               # everything CI runs: format, lint, types, contract types, unit tests, build, e2e
```

| Command | What it does |
|---|---|
| `npm run dev` | Development server with the mock API (`.env.development`) |
| `npm run dev:stack` | Development server on the real API of the local Docker Compose stack (`.env.stack`, proxy in `vite.config.ts`; see "Development against the local stack") |
| `npm test` | Unit and component tests (Vitest, Testing Library, MSW in Node) |
| `npm run test:coverage` | The same with V8 coverage (`coverage/`: HTML, LCOV, JSON summary); fails below 70% of lines |
| `npm run test:e2e` | End-to-end tests (Playwright, Chromium; page objects in `e2e/pages/`, scenarios SC1-SC3 and error paths) against the built demo; run `npm run build:demo` first |
| `npm run lint` / `npm run typecheck` / `npm run format:check` | ESLint (strict type-checked, jsx-a11y, layer rules), `tsc -b`, Prettier |
| `npm run api:types` | Regenerates `src/shared/api/schema.gen.ts` from `docs/api/openapi.yaml`; `npm run api:check` fails when it is out of date |
| `npm run build` | Production build that calls the real API (`.env.production`, `VITE_API_MOCK=false`); the mock is left out (build constant), and so is `mockServiceWorker.js` (`vite.config.ts`) |
| `npm run check:production` | `npm run build`, then `scripts/check-production-build.mjs`: fails if `dist/` contains the Mock Service Worker, its code or the demo session (also run by the image build) |
| `npm run test:system` | System test against the running Docker Compose stack (`e2e/system/`); started by `scripts/system/system-test.sh`, see [docs/testing/README.md](../testing/README.md) |
| `npm run build:demo` | Production build with the mock API (`.env.demo`), used by e2e tests, Lighthouse and the static demo |
| `npm run build:pages` | Demo build for GitHub Pages (base path `/bsc-diploma-query-optimizer/`, `404.html` fallback) |
| `npm run analyze` | Demo build plus the bundle treemap `dist/bundle-report.html` |
| `npm run lighthouse` | Lighthouse user flow, desktop and mobile; writes `docs/frontend/lighthouse/` |
| `npm run deploy:cloudflare` | Demo build uploaded to Cloudflare Pages (project `qopt-demo`) |

Configuration comes from Vite environment files (see [`qopt-web/.env.example`](../../qopt-web/.env.example)):
`VITE_API_BASE_URL` (default `/api/v1`) and `VITE_API_MOCK` (`true` = mock API in the browser). Nothing secret is
configured on the client: the session is an HttpOnly cookie set by the platform, and the CSRF token is read from its
cookie for each state-changing request.

### Development against the local stack
`npm run dev:stack` serves the SPA on http://localhost:5173 without the mock and forwards `/api`, `/oauth2`,
`/login/oauth2` and `/logout` to the stack's reverse proxy (`QOPT_STACK_URL`, default `http://localhost:8088`). The
Host header is kept, so `qopt-api` sends Keycloak the redirect address of the development server
(`http://localhost:5173/login/oauth2/code/keycloak`) and returns there after sign-in and sign-out. Keycloak accepts only
the redirect addresses the realm was imported with, so start the stack for this with `QOPT_PUBLIC_URL=http://localhost:5173`
in `.env` (on a fresh volume: the realm is imported once), or add the two addresses to the client `qopt-api` in the
Keycloak admin console. Checked on 2026-11-25: sign-in through Keycloak, `GET /api/v1/session` 200, sign-out back to
`/sign-in` with the session ended (204).

```bash
docker compose up -d                                   # with QOPT_PUBLIC_URL=http://localhost:5173 in .env
cd qopt-web && npm run dev:stack
```

### Demo accounts (mock API only)
The demo has no Keycloak (ADR 0019): "Continue to sign in" opens the demo sign-in page (`/demo-sign-in`), which lists
them. Every account uses the password `demo`, a public value of the mock server (`src/mocks/data.ts`); the real
platform has no default passwords (`docs/database/security.md`).

| E-mail | Roles | Shows |
|---|---|---|
| `developer@example.org` | Developer | Problems, Verify, own verifications |
| `tech.lead@example.org` | Tech lead, Developer | Decision panel (Accept, Reject, Reopen) |
| `dba@example.org` | DBA | Add database copy |
| `admin@example.org` | Administrator | Register project, access keys, Administration |
| `former@example.org` | Developer, deactivated | ERR-02 on SCR-01 after the demo sign-in |

Error paths of the demo: any other password gives ERR-01; `sessionStorage.setItem('qopt.mock.fail', 'problems')` in
the browser console makes the problem list fail with 500 (ERR-11); a workload "last hour" gives ERR-07; Visits Service
has no database copy (I-03, ERR-05); Billing API has no queries yet (E-03).

### Deployment
**Live demo: https://qopt-demo.pages.dev** (Cloudflare Pages, mock API, PetClinic example data; demo accounts above).

![Verification result in the live demo](demo-verification-result.png)

*Verification result (SCR-09) in the live demo, signed in as the tech lead.*

Deploy again after a change (needs `npx wrangler login` once, with the owner's Cloudflare account):

```bash
cd qopt-web && npm run deploy:cloudflare   # builds the demo and uploads dist/ to the Pages project qopt-demo
```

Cloudflare Pages serves `index.html` for addresses that are not files, so deep links work without extra rules. The
demo build has no source maps, because the repository is private. Also prepared, not used: `npm run build:pages` and
[`.github/workflows/pages.yml`](../../.github/workflows/pages.yml) for GitHub Pages (needs a public repository or a
paid plan, and working GitHub Actions).

## Where each part of the Front-end criterion is implemented
Paths are relative to `qopt-web/` unless they start with `docs/`.

### Minimum level
| Requirement | Implementation |
|---|---|
| SPA with React 18+, TypeScript strict, Vite | `package.json`, `tsconfig.app.json` (`strict`, `noUncheckedIndexedAccess`), `vite.config.ts`, `src/main.tsx` |
| Routing with lazy routes | `src/app/router/routes.tsx` (`lazy` per page), `src/app/App.tsx` |
| Routes: sign in, applications list, connect application, problems with detail, verification result, decisions, administration, not found | `/sign-in`, `/projects` (applications = projects, SCR-02), Register project dialog + `/projects/:id/settings/connection` (SCR-03, SCR-04), `/projects/:id/problems[/:problemId]` (SCR-05, SCR-06), `/projects/:id/verifications/:vid` (SCR-08, SCR-09), `/projects/:id/suggestions` + decision panel (SCR-10, SCR-09), `/admin/users`, `/admin/projects` (SCR-13), `*` (SCR-14) |
| Role-based route guards (UX spec 3.3) | `src/app/router/guards.tsx` (`RequireAccess`, `AdminGuard`), rules in `src/entities/session/model/permissions.ts` (`can`, `canOpen`) |
| Server state | TanStack Query: `src/entities/*/api/*.ts`, client in `src/app/providers/query-client.ts` |
| Global client state (user and role, theme, toasts) | Zustand: `src/entities/session/model/store.ts`, `src/features/switch-theme/model/theme-store.ts`, `src/shared/ui/toast-store.ts`, `src/shared/api/connection-store.ts`, `src/shared/lib/page-error-store.ts` |
| Local state | React hooks in components (dialogs, filters input, copy state) |
| Forms with validation and the exact spec texts | React Hook Form + Zod: `src/features/sign-in` (V-01..V-03, ERR-01; the demo stand-in for the Keycloak page), `src/features/register-project` (V-04, V-05, ERR-03, ERR-04, S-01, C-01), also `start-verification`, `decide-suggestion`, `manage-users`; texts in `src/shared/config/messages.ts` |
| Separation of UI, pages, hooks and services | Feature-Sliced Design layers; API calls only in `src/entities/*/api`, one client in `src/shared/api/client.ts` |
| Typed models from the OpenAPI contract | `src/shared/api/schema.gen.ts` (generated), aliases in `src/shared/api/types.ts`; `npm run api:check` |
| No `any` | ESLint `@typescript-eslint/no-explicit-any: error`, strict type-checked rules; no exceptions in the code |
| One API client: typed requests, base URL from env, auth handling, no secrets | `src/shared/api/client.ts` (base URL from `src/shared/config/env.ts`, CSRF header from cookie, `credentials: same-origin`) |
| Mock API from the contract with PetClinic data | `src/mocks/handlers.ts`, `src/mocks/data.ts`, `src/mocks/db.ts`; contract `docs/api/openapi.yaml` (marked DRAFT) |
| Global error handling: error boundary + interceptor for 401, 403, 404, 500 with toasts | `src/app/ErrorBoundary.tsx`, `src/app/router/RouteError.tsx`, `src/shared/api/interceptor.ts` (`classifyApiError`), carried out in `src/app/providers/query-client.ts` |
| Skeleton loading and empty states | `SkeletonRows`, `SkeletonBlock`, `EmptyState` in `src/shared/ui/Layout.tsx`, `useDelayedFlag` (300 ms) in `src/shared/lib/hooks.ts`; E-01..E-08 on the list pages |
| Responsive layout | `src/widgets/app-shell/*.module.css` (sidebar 200 px, icons below 1280 px, top bar and menu below 768 px), pane to full page below 1280 px (`src/pages/problems/ProblemsPage.tsx`) |
| Reusable and layout components | `src/shared/ui/*` (Button, TextField, Select, Chip, Banner, Toast, Dialog, Table, Tabs, CodeBlock, PageHeader, Card, MetricRow), `src/widgets/app-shell` |
| Data table with filtering, search and sorting | `src/widgets/problems-table/ProblemsTable.tsx`, `src/features/filter-problems/*`, logic `src/entities/problem/model/filter.ts` |
| Logging through one module | `src/shared/lib/logger.ts` (ESLint `no-console` everywhere else) |

### Maximum level
| Direction | Implementation |
|---|---|
| 1. Advanced architecture: Feature-Sliced Design, feature modules, lazy routes | Layers `app`, `pages`, `widgets`, `features`, `entities`, `shared`; import rules enforced by ESLint (`eslint.config.js`, `no-restricted-imports` per layer); lazy routes in `src/app/router/routes.tsx`; [architecture.md](architecture.md) |
| 2. Performance: code splitting, memoization, bundle analysis, Lighthouse 90+ | One chunk per route, vendor chunks (`vite.config.ts`), charts and forms only on their routes; `useMemo` for filtering and sorting (`ProblemsPage.tsx`), `memo` table rows and charts; `npm run analyze` -> [bundle/bundle-report.html](bundle/bundle-report.html); Lighthouse 95-100 on all categories, desktop and mobile: [lighthouse/README.md](lighthouse/README.md) |
| 3. Advanced UI and UX: component kit, charts, light and dark theme, motion with reduced motion, WCAG 2.2 AA | Kit in `src/shared/ui` from the Figma tokens (`src/shared/styles/tokens.css`); charts `src/widgets/verification-result/RunsChart.tsx` (Recharts) and `CertaintyChart.tsx` (SVG); theme switch System/Light/Dark in the account menu (`src/features/switch-theme`); motion tokens of spec 6.7 and `prefers-reduced-motion` (`tokens.css`, `global.css`); axe checks in Light and Dark, keyboard flow (`e2e/accessibility.spec.ts`) |

### Testing
| Requirement | Implementation |
|---|---|
| Unit tests for at least 5 key parts | API client `src/shared/api/client.test.ts`; error interceptor `src/shared/api/interceptor.test.ts`; problems table filtering `src/entities/problem/model/filter.test.ts`; connect application form `src/features/register-project/model/schema.test.ts` and `ui/RegisterProjectDialog.test.tsx`; role guard `src/entities/session/model/permissions.test.ts` and `src/app/router/guards.test.tsx`; also sign-in, verify and decision forms, ERR-09 conflict, safe redirect (81 tests) |
| At least 2 e2e tests against the mock API: SC1, SC2, an error path | `e2e/sc1-connect-application.spec.ts`; `e2e/sc2-problem-to-result.spec.ts` (problem to result and accept; start a verification); `e2e/errors.spec.ts` (ERR-01, ERR-11, 401, 403, 404); `e2e/accessibility.spec.ts` (21 tests, incl. the phone layout) |
| One command, in CI | `npm run verify`; job `web` in `.github/workflows/ci.yml` |

## Known limitations
- The production build (`npm run build`, image `qopt-web`) calls the JSON API of `qopt-api` and signs in through
  Keycloak; the system test (B12) runs it against the Docker Compose stack. The demo builds still show mock data.
- The mock API keeps its data in the browser tab: a reload resets it, two tabs do not share it.
- The Live view (SCR-15, US6.1) and the AI assistant block (US3.4) are not built (Should stories).
- Usability sessions (spec section 9) have not been run on this interface yet.
- The server-rendered pages that the SPA replaced (ADR 0011) were deleted with `qopt-platform` in step B11; the JSON
  API of `qopt-api` implements every operation of the contract.
