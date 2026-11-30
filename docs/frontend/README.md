# Front-end: qopt-web (React single page application)

The user interface of the Query Optimizer Platform: a single page application in [`qopt-web/`](../../qopt-web), built
from the [UX specification](../ux/ux-specification.md) and the Figma file "Query Optimizer UX". It replaced the
Thymeleaf and htmx pages (ADR 0011).

The production build calls the JSON API of `qopt-api` (contract [`docs/api/openapi.yaml`](../api/openapi.yaml)). The
demo builds use a mock server (Mock Service Worker) that answers the same contract in the browser with Spring
PetClinic data. **All numbers in the demo are example values, not measurements.**

| Document | Content |
|---|---|
| [architecture.md](architecture.md) | Layers, state, routing and guards, error handling, theming |
| [user-flows.md](user-flows.md) | Scenarios SC1-SC3 as routes |
| [api.md](api.md) | How the client uses the API, examples, error codes |
| [tech-stack.md](tech-stack.md) | Every library with the reason and the rejected alternative |
| [lighthouse/README.md](lighthouse/README.md) | Lighthouse results, desktop and mobile |
| [bundle/bundle-report.html](bundle/bundle-report.html) | Bundle treemap (open in a browser) |
| [../adaptive-ui/README.md](../adaptive-ui/README.md) | Adaptive layout and device tests |

## Install, run, test, build
Node.js 20.19+ (tested with 22 and 26), npm 10+. No backend needed for the demo.

```bash
cd qopt-web
npm ci                            # pinned dependencies
npx playwright install chromium   # once, for e2e tests and Lighthouse
npm run dev                       # http://localhost:5173 with the mock API
npm run verify                    # everything CI runs: format, lint, types, contract types, unit tests, build, e2e
```

| Command | What it does |
|---|---|
| `npm run dev` / `dev:stack` | Dev server with the mock API / against the local Docker Compose stack (below) |
| `npm test` / `test:coverage` | Vitest unit and component tests; with V8 coverage, fails below 70 % of lines |
| `npm run test:e2e` | Playwright (page objects in `e2e/pages/`, SC1-SC3, error paths) on the demo build; run `build:demo` first |
| `npm run lint` / `typecheck` / `format:check` | ESLint (strict, jsx-a11y, layer rules), `tsc -b`, Prettier |
| `npm run api:types` / `api:check` | Regenerate `src/shared/api/schema.gen.ts` from the contract / fail if out of date |
| `npm run build` | Production build on the real API; mock and `mockServiceWorker.js` left out |
| `npm run check:production` | `build`, then fail if `dist/` contains the mock or the demo session |
| `npm run test:system` | System test on the compose stack ([docs/testing/README.md](../testing/README.md)) |
| `npm run build:demo` / `build:pages` | Demo build with the mock / the same for GitHub Pages |
| `npm run analyze` / `lighthouse` | Bundle treemap / Lighthouse user flow into `docs/frontend/lighthouse/` |
| `npm run deploy:cloudflare` | Upload the demo build to Cloudflare Pages (`qopt-demo`) |

Configuration ([`.env.example`](../../qopt-web/.env.example)): `VITE_API_BASE_URL` (default `/api/v1`) and
`VITE_API_MOCK`. Nothing secret on the client: the session is an HttpOnly cookie, the CSRF token is read from its cookie.

### Development against the local stack
`npm run dev:stack` forwards `/api`, `/oauth2`, `/login/oauth2` and `/logout` to the stack's proxy (`QOPT_STACK_URL`,
default `http://localhost:8088`) and keeps the Host header, so Keycloak redirects back to port 5173. Keycloak accepts
only the redirect addresses it was imported with: start the stack with `QOPT_PUBLIC_URL=http://localhost:5173` in
`.env` (fresh volume), or add the addresses to client `qopt-api` in the admin console. Checked on 2026-11-25
(sign-in, `GET /api/v1/session` 200, sign-out 204).

```bash
docker compose up -d
cd qopt-web && npm run dev:stack
```

### Demo accounts (mock API only)
No Keycloak in the demo (ADR 0019): "Continue to sign in" opens `/demo-sign-in`. Password for every account: `demo`
(public value of the mock, `src/mocks/data.ts`); the real platform has no default passwords.

| E-mail | Roles | Shows |
|---|---|---|
| `developer@example.org` | Developer | Problems, Verify, own verifications |
| `tech.lead@example.org` | Tech lead, Developer | Decision panel (Accept, Reject, Reopen) |
| `dba@example.org` | DBA | Add database copy |
| `admin@example.org` | Administrator | Register project, access keys, Administration |
| `former@example.org` | Developer, deactivated | ERR-02 after sign-in |

Error paths: wrong password → ERR-01; `sessionStorage.setItem('qopt.mock.fail', 'problems')` → problem list fails with
500 (ERR-11); workload "last hour" → ERR-07; Visits Service has no database copy (I-03, ERR-05); Billing API has no
queries (E-03).

### Deployment
**Live demo: https://qopt-demo.pages.dev** (Cloudflare Pages, mock API).

![Verification result in the live demo](demo-verification-result.png)

*Verification result (SCR-09), signed in as the tech lead.*

Redeploy with `npm run deploy:cloudflare` (needs `npx wrangler login` once with the owner's account). Deep links work
without extra rules; the demo has no source maps (private repository). Prepared but unused: `build:pages` and
[`.github/workflows/pages.yml`](../../.github/workflows/pages.yml) for GitHub Pages.

## Where each part of the Front-end criterion is implemented
Paths are relative to `qopt-web/` unless they start with `docs/`.

### Minimum level
| Requirement | Implementation |
|---|---|
| React 18+, TypeScript strict, Vite | `package.json`, `tsconfig.app.json` (`strict`, `noUncheckedIndexedAccess`), `vite.config.ts` |
| Lazy routes | `src/app/router/routes.tsx` |
| Routes | `/sign-in`, `/projects` (SCR-02), Register project + `/projects/:id/settings/connection` (SCR-03, SCR-04), `/projects/:id/problems[/:problemId]` (SCR-05, SCR-06), `/projects/:id/verifications/:vid` (SCR-08, SCR-09), `/projects/:id/suggestions` + decision panel (SCR-10), `/admin/users`, `/admin/projects` (SCR-13), `*` (SCR-14) |
| Role-based guards (UX spec 3.3) | `src/app/router/guards.tsx`, rules in `src/entities/session/model/permissions.ts` |
| Server / global / local state | TanStack Query in `src/entities/*/api`; Zustand stores (session, theme, toasts, connection, page error); React hooks |
| Forms with validation and spec texts | React Hook Form + Zod in `src/features/*` (sign-in, register-project, start-verification, decide-suggestion, manage-users); texts in `src/shared/config/messages.ts` |
| Separation of layers | Feature-Sliced Design; API calls only in `src/entities/*/api` through `src/shared/api/client.ts` |
| Typed models, no `any` | generated `src/shared/api/schema.gen.ts`, `npm run api:check`; ESLint `no-explicit-any: error` |
| One API client | `src/shared/api/client.ts` (base URL from env, CSRF header, `credentials: same-origin`) |
| Mock API from the contract | `src/mocks/handlers.ts`, `data.ts`, `db.ts` |
| Global error handling (401, 403, 404, 500 with toasts) | `src/app/ErrorBoundary.tsx`, `router/RouteError.tsx`, `src/shared/api/interceptor.ts`, `providers/query-client.ts` |
| Skeletons and empty states | `src/shared/ui/Layout.tsx`, `useDelayedFlag` (300 ms); E-01..E-08 |
| Responsive layout | breakpoints of ADR 0014 (`src/shared/config/breakpoints.json`), `src/widgets/app-shell`; see [adaptive UI](../adaptive-ui/README.md) |
| Reusable components | `src/shared/ui/*`, `src/widgets/app-shell` |
| Table with filter, search, sort | `src/widgets/problems-table`, `src/features/filter-problems`, `src/entities/problem/model/filter.ts` |
| One logging module | `src/shared/lib/logger.ts` (ESLint `no-console` elsewhere) |

### Maximum level
| Direction | Implementation |
|---|---|
| 1. Architecture: FSD, feature modules, lazy routes | layers `app`, `pages`, `widgets`, `features`, `entities`, `shared`; import rules in `eslint.config.js`; [architecture.md](architecture.md) |
| 2. Performance | chunk per route and vendor chunks (`vite.config.ts`); `useMemo`/`memo` in the problems table and charts; [bundle report](bundle/bundle-report.html); Lighthouse 95-100 in all categories ([results](lighthouse/README.md)) |
| 3. UI and UX | kit in `src/shared/ui` from Figma tokens (`tokens.css`); charts `RunsChart.tsx` (Recharts), `CertaintyChart.tsx` (SVG); Light/Dark/System theme; `prefers-reduced-motion`; axe in both themes and keyboard flow (`e2e/accessibility.spec.ts`) |

### Testing
| Requirement | Implementation |
|---|---|
| Unit tests for ≥ 5 key parts | `src/shared/api/client.test.ts`, `interceptor.test.ts`; `src/entities/problem/model/filter.test.ts`; `src/features/register-project` (`schema.test.ts`, `RegisterProjectDialog.test.tsx`); `permissions.test.ts`, `guards.test.tsx`; plus forms, ERR-09, safe redirect |
| ≥ 2 e2e tests on the mock API | `e2e/sc1-connect-application.spec.ts`, `e2e/sc2-problem-to-result.spec.ts`, `e2e/errors.spec.ts` (ERR-01, ERR-11, 401, 403, 404), `e2e/accessibility.spec.ts` |
| One command, in CI | `npm run verify`; job `web` in `.github/workflows/ci.yml` |

## Known limitations
- The demo builds show mock data; the mock keeps it in the browser tab (a reload resets it, tabs do not share it).
- Live view (SCR-15, US6.1) and the AI assistant block (US3.4) are not built (Should stories).
- Usability sessions (spec section 9) have not been run on this interface yet.
