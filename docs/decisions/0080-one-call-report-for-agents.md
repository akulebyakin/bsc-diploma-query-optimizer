# ADR 0080: One-call report for AI agents and a local agent key

- Status: accepted (owner, project thread 2026-12-25)
- Date: 2026-12-25
- Amends: ADR 0063 (MCP endpoint for AI agents)

## Context
The owner ran qopt locally next to a work project and wanted Claude Code to get every finding, the statistics and
where and how to fix each one, then change the code. With the tools of ADR 0063 this took one call per problem
and suggestion; `list_problems` stops at 20 and at 30 days; a key needed a sign-in and the profile page.

## Decision
| Part | Decision |
|---|---|
| Tool `get_report` | one read-only call: project and connection, totals (by type, by fix kind, total time, places in code), places in code by total time, and up to 100 open problems of any date with place in code, statement (first 400 characters), and fix |
| Fix kinds | `SUGGESTION` (change + latest verdict), `ADVICE` (text of the check), `NONE` (reason the analysis stored) |
| Order | total time, not share: shares of endpoint time do not add up across endpoints |
| Local key | `scripts/local/qopt-local.sh mcp` creates the user "Local agent" (Developer) and a VERIFY key of the local project as `qopt_api`, keeps it in `.env`, replaces it a day before expiry, prints `claude mcp add ...` |
| Server instructions | start with `get_report` |

## Consequences
- An agent reads the whole report in one call (about 600 characters per problem, under the 60 000 limit for 100).
- Quality of the report (reasons, shares, place in code) comes from the analysis; fixes there show up here unchanged.
- The local key never leaves the machine; production keys still come from the profile page only.
