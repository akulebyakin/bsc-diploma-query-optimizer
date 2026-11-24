# Architecture of qopt-web

Decision: ADR 0011 (React SPA replaces the Thymeleaf and htmx pages). Stack reasons: [tech-stack.md](tech-stack.md).

![Architecture of qopt-web](diagrams/architecture.png)

*Figure 1. Layers, state and the API boundary. Source: [`diagrams/architecture.mmd`](diagrams/architecture.mmd).*

## Approach: Feature-Sliced Design
The code is split by **layer** (how general a piece is) and inside a layer by **slice** (which part of the domain it
belongs to). A layer may import only from the layers below it; ESLint enforces this (`no-restricted-imports` per
layer in `qopt-web/eslint.config.js`), so a violation fails `npm run lint`.

| Layer | Holds | Examples |
|---|---|---|
| `app` | Start-up, providers, router, guards, global error handling | `App.tsx`, `router/routes.tsx`, `router/guards.tsx`, `providers/query-client.ts`, `ErrorBoundary.tsx` |
| `pages` | One folder per route; composes widgets and features; loaded lazily | `problems`, `verification`, `sign-in`, `admin` |
| `widgets` | Large blocks used by pages | `app-shell`, `problems-table`, `problem-details`, `verification-result` (charts), `verification-progress` |
| `features` | One user action each, with its form and validation | `sign-in`, `register-project`, `filter-problems`, `start-verification`, `decide-suggestion`, `cancel-verification`, `manage-users`, `add-snapshot`, `switch-theme` |
| `entities` | Domain objects: API hooks, labels, small UI (chips), business rules | `session` (permissions of UX spec 3.3), `problem` (filters), `suggestion` (verdict texts), `verification`, `project`, `user`, `snapshot` |
| `shared` | No domain knowledge: component kit, API client, config, helpers, styles | `ui`, `api`, `config`, `lib`, `styles` |

Why this approach: the screens of the specification share the same objects (a suggestion appears on SCR-06, SCR-07,
SCR-09 and SCR-10), so placing rules and API calls once in `entities` avoids four copies; actions (accept, reject,
verify) are independent of the page that shows them, so they live in `features`; the layer rule keeps the
dependencies one-directional, which makes each part testable alone.

## State
| Kind | Where | Tool | Examples |
|---|---|---|---|
| Server state | Cache keyed by resource and parameters | TanStack Query (`entities/*/api`) | problems of a project and period, a verification polled every 5 s while running |
| Global client state | Small stores | Zustand | signed-in user and roles, theme choice (persisted), toasts, "connection lost" banner, page-level 403/404 |
| URL state | Address bar | React Router search params | problem filters, sort, `view=full`; shareable and Back works (UX spec 3.2) |
| Local state | Components | `useState`, React Hook Form | dialog open, typed values, "Copied" for 2 s |

The session itself is an HttpOnly cookie; the client only keeps the user object the platform returns.

## Routing and guards
All routes are in `src/app/router/routes.tsx`; every page is a lazy chunk. `RequireAccess` wraps the signed-in shell
and decides with `canOpen` (pure, tested):
- guest -> `/sign-in?next=<address>`; after sign-in the user returns there (`safeNextPath` accepts only paths of this
  application, so a link cannot redirect to another site);
- signed in without the role -> SCR-14 "Access denied" (Administration needs ADMINISTRATOR; Verify needs DEVELOPER,
  TECH_LEAD or DBA);
- actions inside pages use `can(user, action)`: a role that can never do an action does not see it, an action that is
  blocked right now is shown disabled with its reason (D10).
The server checks every request again; the client rules only shape the interface.

Navigation diagram and scenarios: [user-flows.md](user-flows.md).

## API layer and error handling
- One client (`shared/api/client.ts`) builds the URL from `VITE_API_BASE_URL`, sends JSON, adds the CSRF header to
  state-changing requests, and turns error responses into `ApiError` with the RFC 9457 body.
- Types come from the contract: `npm run api:types` generates `schema.gen.ts`; `api:check` in CI fails when the
  contract and the types differ.
- The interceptor is a pure function, `classifyApiError(error, { kind, path })` (unit tested). The QueryClient
  (`app/providers/query-client.ts`) carries out its decision for every query and mutation:

| Response | Page load (query) | Action (mutation) |
|---|---|---|
| network failure | banner ERR-13, polling continues | banner ERR-13 |
| 401 | session ended: SCR-01 with I-02, then back to the same address | same |
| 403 | SCR-14 "Access denied" in place, address kept | toast ERR-17 |
| 404 | SCR-14 "Not found" in place | toast ERR-18 |
| 5xx | ERR-11 in place of the list with "Try again"; filters kept | toast ERR-19 with the reference |
| 409, 422 | - | shown by the form next to the field or in its banner (ERR-03, ERR-06, ERR-09, V-xx) |

- Render errors: `ErrorBoundary` (whole application) and `RouteError` (per route, e.g. a chunk that fails to load)
  show ERR-19 with a reference that is also written to the log.
- Logging: `shared/lib/logger.ts` is the only module that may use `console` (ESLint `no-console`); it logs method,
  path, status and code, never request bodies or personal data.

## Mock API
`src/mocks/` implements `docs/api/openapi.yaml` with Mock Service Worker: in the browser (development, the static
demo) through a service worker, in unit tests through `msw/node`. It enforces the same rules the platform must:
roles of UX spec 3.3, validation limits, status transitions of `docs/database`, conflicts (409), and simulates a
running verification (queued, four steps, result). Demo data follow the examples of the UX specification for Spring
PetClinic. When the platform implements the contract, `VITE_API_MOCK=false` switches the client to it; no other code
changes.

## Visual system
- Tokens: `shared/styles/tokens.css` holds the Figma variables of collection "Color" (Light and Dark), type scale,
  spacing, radius, sizes and motion (spec 6.2-6.4, 6.7); values checked against the Figma file
  (`get_variable_defs` of frame 22:262) and identical.
- Components: CSS Modules only, no inline style objects except computed widths (share bar, progress bar, skeleton).
  One Chip with tones, one Banner with four tones, four button variants (spec 6.6).
- Theme: System, Light or Dark in the account menu (`features/switch-theme`), stored in local storage and applied
  before the first paint by a small script in `index.html`, so Dark users do not see a light flash.
- Motion: only the transitions of spec 6.7 (pane slide, dialog grow, toast rise, banner drop, verdict fade, expand);
  all durations become 0 with `prefers-reduced-motion: reduce`; charts and numbers never animate.

## Accessibility (WCAG 2.2 AA)
- Landmarks (`main`, `nav`, `aside` with names), one `h1` per page, focus moves to the page title after navigation
  and to the pane title when a problem opens; Esc closes the pane and returns focus to the row.
- Every control has a visible label; errors are linked with `aria-describedby` and announced (`role="alert"` for
  errors, `aria-live="polite"` for progress and toasts); sort state with `aria-sort`.
- Status never by colour alone: chips have icon and text, the request strip uses a pattern, the run chart uses shapes.
- Dialogs use the native `<dialog>` (focus kept inside, returned to the trigger, Esc cancels).
- Checked by axe in Light and Dark on five screens and by a keyboard test (`e2e/accessibility.spec.ts`); Lighthouse
  accessibility 100 on every audited page.

## Performance
- Code splitting: one chunk per route; vendor chunks for React and the router, TanStack Query and Zustand, and the
  forms libraries; Recharts only in the verification chunk; the mock worker only when `VITE_API_MOCK=true`.
- Initial JavaScript about 104 kB gzip (app 15.7, React and router 77.4, Query and Zustand 11.3).
- Memoization where it pays: filtering and sorting of the problem list (`useMemo`), table rows and charts (`memo`),
  stable callbacks for row handlers; skeletons only after 300 ms so fast answers do not flash.
- Measured with Lighthouse (desktop and mobile): [lighthouse/README.md](lighthouse/README.md).
