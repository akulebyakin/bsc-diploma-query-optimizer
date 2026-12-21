# ADR 0063: MCP endpoint for AI agents

- Status: accepted
- Date: 2026-12-21

## Context
Developers fix code with AI agents (Claude Code, Cursor). The agent should read what qopt found and ask qopt to prove
a fix, without a person copying text between the two. The chat assistant (ADR 0046) already has five read-only
tools. Constraints: one project per agent, no new rights beyond the person's roles, no change to verdicts by an
agent, owner's choice of scope "read + start verification" (2026-12-21).

## Options
| Criterion | A: MCP endpoint in qopt-api | B: REST + scripts token (`qopt-scripts`) | C: Webhooks only |
|---|---|---|---|
| Agent setup | one URL + header | own client code | own receiver |
| Identity | the person's own key | shared account | none |
| Token lifetime | 90 days, revocable | 5 minutes | - |
| Reuse | the five assistant tools | - | - |
| Agent can ask for proof | yes | yes | no |

## Decision
Option A.

| Part | Choice |
|---|---|
| Transport | MCP Streamable HTTP, stateless: one JSON-RPC message per `POST /api/v1/mcp`, JSON answer, no SSE; `GET` 405 |
| Revisions | `2026-07-28` (stateless, `server/discover`, version in `_meta`) and `2025-11-25`, `2025-06-18`, `2025-03-26` (`initialize`) |
| Credential | agent key `qak_` + 43 characters; SHA-256 digest and last four characters stored (`agent_key`, V28) |
| Key | per person and project; scope `READ` or `VERIFY`; 90 days; revoked, never deleted |
| Rights | the owner's roles, read on every request; `VERIFY` adds `request_verification` and `cancel_verification` only where the roles allow them |
| Tools | 10 (table in [`docs/agents/README.md`](../agents/README.md)); no decide, snapshots, keys or users |
| Results | `{tool, notice, data}`: data, not instructions; cut at 60 000 characters |
| Limits | 60 tool calls per key and minute; metric `qopt.mcp.tool.calls{tool,outcome}` |
| Security chain | own filter chain for `/api/v1/mcp` only: bearer agent key, no session, no CSRF |

## Consequences
| Effect | |
|---|---|
| Easier | closed loop: detect, fix in the IDE, prove by replay (US4.2) from the agent |
| Easier | revoke one agent without touching the person's sign-in |
| Harder | a second credential type to audit (`docs/database/security.md`) |
| Risk | prompt injection through SQL text in results: results are marked as data; tools that change data need `VERIFY` |
| Later | webhooks (verification done, new problem), resources, more than one project per key |
