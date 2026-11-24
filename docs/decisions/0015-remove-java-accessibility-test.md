# ADR 0015: Remove the Java accessibility test of the retired server pages

- Status: accepted (owner's request before merging the Adaptive UI pull requests, 2026-11-25)
- Date: 2026-11-25
- Deciders: owner
- Amends the Consequences of ADR 0011 ("`AccessibilityTest` (Java) covers the retired pages until they are
  deleted"). The rest of ADR 0011 stays: the retired pages and the integration tests that use them stay until the
  JSON API replaces them.

## Context
ADR 0011 made `qopt-web` the one user interface and kept the earlier server-rendered pages behind a switch that is
off by default. `AccessibilityTest` still checked those pages in Playwright for Java with a vendored copy of the IBM
Equal Access engine. It checks an interface no user sees and adds a 150 MB browser download to `./mvnw test`; the
owner asked for it to be removed so that `./mvnw verify` passes on the stacked Adaptive UI branches. Accessibility of the shipped interface is
checked in `qopt-web` with axe in Light and Dark on 11 emulated devices (ADR 0014).

## Options
| Criterion | A. Keep and repair the Java test | B. Remove it |
|---|---|---|
| Checks the interface users see | No | - (the `qopt-web` checks do) |
| Cost per build | browser download, about a minute | none |
| Evidence of the first accessibility pass | kept running | kept as a record in `docs/ux/accessibility-report.md` |

## Decision
Option B. `AccessibilityTest`, the vendored engine in `qopt-platform/src/test/resources/a11y/`, the Playwright for
Java test dependency and the CI artifact path `qopt-platform/target/a11y/` are removed.

## Consequences
- Easier: `./mvnw test` needs no browser; one accessibility check, on the shipped interface.
- Harder: the retired pages are no longer checked for accessibility. They are off by default and are deleted
  together with their integration tests when the JSON API exists (ADR 0011).
- `docs/ux/accessibility-report.md` section 1 holds the current checks; its later sections are the record of the
  first pass.
