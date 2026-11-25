# ADR 0011: React single page application replaces the Thymeleaf and htmx interface

- Status: accepted (owner, 2026-11-24); contract conventions amended by ADR 0021
- Date: 2026-11-24
- Deciders: owner
- Supersedes the user-interface part of ADR 0007 (option A, "Thymeleaf pages and htmx"). The rest of ADR 0007
  (Spring Boot monolith, Java 21, PostgreSQL, Flyway, Maven) stays. Amends ADR 0009: form sign-in becomes a JSON
  sign-in endpoint with the same session cookie (see "Consequences").

## Context
ADR 0007 chose server-rendered pages to keep one language and one build, because the user interface is not the
research contribution. Issues #59 to #63 built SCR-01 to SCR-14 that way (pull requests #86 to #92).

The university Front-end criterion for the diploma materials (due 2026-11-25; wording given by the owner) has a
minimum and a maximum level. They ask for a single page application with a component framework and TypeScript, routing
with route guards, server state and client state management, form validation, a typed API layer with error
interception, unit and end-to-end tests, and, for the maximum, a modular architecture with lazy routes,
performance measurements and an own component kit with themes and accessibility. Server-rendered Thymeleaf pages
with htmx fragments cannot show most of these points: there is no client-side routing, no client state, no typed
API layer and no component tests on the client.

Constraints: one developer (R1); the research schedule must not slip; the UX specification
(`docs/ux/ux-specification.md`) and the Figma file "Query Optimizer UX" stay the visual source of truth; there must
be exactly one user interface, so that usability sessions (section 9 of the specification) test what is shipped.

## Options
| Criterion | A. Keep Thymeleaf + htmx (ADR 0007) | B. React SPA next to the Thymeleaf pages | C. React SPA, Thymeleaf pages retired |
|---|---|---|---|
| Meets the Front-end criterion | No | Yes | Yes |
| Number of interfaces to keep in line with the specification | 1 | 2 | 1 |
| Languages and builds | Java, one build | Java + TypeScript, two builds | Java + TypeScript, two builds |
| Needs a JSON API in the platform | No | Yes | Yes |
| Works against the real backend today | Yes | Thymeleaf yes, SPA only with the mock API | Only with the mock API until the JSON API exists |
| Risk to the research schedule | Low | High (two UIs drift) | Medium |

## Decision
Option C.
- New module `qopt-web/`: React 18, TypeScript in strict mode, Vite; architecture Feature-Sliced Design; stack and
  reasons in `docs/frontend/tech-stack.md`.
- The client talks to the platform only through the JSON API described in `docs/api/openapi.yaml` (draft, OpenAPI
  3.1). Until the platform implements it, the SPA runs against a mock server (Mock Service Worker) generated from
  the same contract, with PetClinic demo data. The contract is the agreement between the two sides.
- The Thymeleaf and htmx pages are retired: their controllers carry `@ServerPages` and are served only with
  `qopt.web.server-pages.enabled=true` (default false), so the platform serves no second interface and `qopt-web` is
  the one user interface. The code and its tests stay until the platform implements the JSON API, because 19 test
  classes (among them `PetClinicAnalysisIT` and `VerificationIT`) check analysis and verification end to end through
  these pages; deleting them first would remove those checks. They are deleted in the pull request that adds the
  JSON API controllers and moves the checks to them.
- Design tokens, message texts (section 5.11), roles (section 3.3) and motion (section 6.7) are taken over
  unchanged; the specification does not change because of this decision.

## Consequences
- Easier: the Front-end criterion can be shown completely; component tests and end-to-end tests run without Docker
  or a database; the interface can be shown as a static site with the mock API.
- Harder: two builds and two test stacks (Maven and npm), both in CI. The platform needs a JSON API under `/api/v1`
  (projects, problems, suggestions, verifications, decisions, users, session). Until it exists, the defense demo of
  the verification gate (PLAN.md step 11) shows the real data through the mock API's demo data or through the
  database, not through the interface. This is the main cost of the decision and is stated as a limitation.
- Sign-in (ADR 0009): the session cookie and CSRF protection stay; the HTML form post becomes `POST
  /api/v1/session` with JSON. The client never stores a password or a token in code or in local storage; with the
  mock API it keeps a random session id in session storage only.
- Accessibility checks move with the interface: axe checks in the Playwright tests of `qopt-web` (Light and Dark);
  `AccessibilityTest` (Java) covers the retired pages until they are deleted. The screenshots of `docs/ux/ui/` stay as
  the record of the retired pages.
- Requirements: US5.1, US5.2, US5.3, US7.1, US7.2 and NFR7 are met by the SPA; their acceptance on real data waits
  for the JSON API.
