# ADR 0084: A catalogue of problem types that follows the checks

- Status: accepted (owner approved the mockup, project thread 2026-12-25)
- Date: 2026-12-25
- Extends ADR 0046 (assistant), ADR 0050 (checks) and ADR 0083 ("Ask AI")

## Context
The owner asked for a list of everything the platform can find, which grows by itself when a check is added, with an
assistant that explains each entry. Names and explanations lived in the SPA and in documentation only.

## Decision
| Part | Choice |
|---|---|
| Source | `qopt/problem-types.json` in `qopt-service-commons`: one card per `ProblemType` |
| A forgotten card | the API does not start and `ProblemTypeCatalogTest` fails |
| Texts and thresholds | `ProblemTypeCardsTest` (worker) compares the numbers in the texts with the default thresholds |
| API | `GET /problem-types`, open to guests: the content is the same for everyone and holds no project data |
| Page | `/problem-types`, `/problem-types/{type}` (SCR-18); outside the projects in the sidebar, on a phone from Problems |
| Colour, icon | stay in the SPA (`labels.ts`); a type it does not know yet gets a neutral look |
| "New" | per browser: a type it has not shown before; nothing is new on the first visit |
| Assistant | a conversation about a `problemType` instead of a problem; three templates; the card is in the system prompt |
| Access to the assistant | after sign-in and with a project, as limits and conversations belong to them |

## Alternatives
| Alternative | Why not |
|---|---|
| Descriptions in the database (`problem_type`) | every text change is a migration; a missing row shows only at run time |
| Descriptions in the SPA | a new check would need a second change that nothing enforces |

## Consequences
- A new check needs its card in the same change (`docs/checks/README.md`, section 5).
- The mock API keeps a copy of the file; the contract test compares it with the server's.
