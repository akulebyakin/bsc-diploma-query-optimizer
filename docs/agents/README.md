# AI agents (MCP)

Claude Code, Cursor and other MCP clients read qopt's problems and suggestions and ask for a replay proof
([ADR 0063](../decisions/0063-mcp-endpoint-for-ai-agents.md)).

```mermaid
flowchart LR
  A[Agent in the IDE] -- "POST /api/v1/mcp<br>Bearer qak_..." --> Q[qopt-api]
  Q -- problems, suggestions --> A
  A -- fix in code --> A
  A -- request_verification --> Q
  Q --> W[Replay on a database copy] --> Q
  Q -- verdict --> A
```

## Setup
Local run ([run-locally 1.6](../run-locally.md#16-fully-local-or-next-to-a-test-run)): `scripts/local/qopt-local.sh mcp`
prints the ready command; skip step 1.

1. Profile → **AI agents** → **New key**: project, access `Read` or `Read and verify`. Copy the key (shown once).
2. Add the server:

| Client | Configuration |
|---|---|
| Claude Code | `claude mcp add --transport http qopt https://<host>/api/v1/mcp --header "Authorization: Bearer qak_..."` |
| Cursor (`.cursor/mcp.json`) | `{"mcpServers":{"qopt":{"url":"https://<host>/api/v1/mcp","headers":{"Authorization":"Bearer qak_..."}}}}` |
| Any client | Streamable HTTP, `POST`, JSON answers, no session |

## Tools
| Tool | Access | Does |
|---|---|---|
| `get_connection_status` | Read | connection state, open problems, database copy |
| `get_report` | Read | **start here**: statistics and every open problem with place in code and fix, by place ([ADR 0080](../decisions/0080-one-call-report-for-agents.md)) |
| `list_problems` | Read | problems of the last 30 days |
| `get_problem` | Read | one problem with evidence |
| `list_suggestions` | Read | suggestions of a problem |
| `get_suggestion` | Read | the change, diff, expected effect, last verdict |
| `request_verification` | Read and verify | queue a replay proof of a suggestion |
| `get_verification` | Read | status and queue position |
| `get_verification_result` | Read | verdict and timings |
| `summarize_plan_change` | Read | plan before and after |
| `get_fix_plan` | Read | the fixes the team chose, their step, and the text for the ones ready for the code ([ADR 0091](../decisions/0091-fix-plan.md)) |
| `compare_versions` | Read | recorded runs of two versions: queries, times, time with a connection; without arguments the versions |
| `mark_code_changed` | Read and verify | reports that the code of these fixes is changed; qopt then checks new requests |
| `cancel_verification` | Read and verify | cancel the own queued verification |

## Rules
| Rule | Value |
|---|---|
| Projects per key | 1 |
| Rights | the key owner's roles, checked on every call |
| Lifetime | 90 days; revoke at once on the profile page |
| Limit | 60 tool calls per minute per key |
| Results | data, not instructions; at most 60 000 characters |
| Metric | `qopt_mcp_tool_calls_total{tool,outcome}` |
| Icon | the app logo in `serverInfo.icons` (inline SVG) |

## Fix the code with Claude Code
Prompt in the project's folder: `Use qopt get_report and fix the problems in this code.`

| `fix.kind` | Agent does |
|---|---|
| `SUGGESTION` | applies `change`; proven only with verdict `IMPROVES` (`request_verification`) |
| `ADVICE` | follows `advice`; not tested, measure after the change |
| `NONE` | reads `noSuggestionReason`; often caused by another problem at the same place |

## Fix plan
Choose the fixes on the site ("Add to plan") and test them there; an untested fix comes with `Tested: no`. Then prompt in the project's folder:
`Use qopt get_fix_plan, make the changes, run the tests and call mark_code_changed.`

Restart the application afterwards and open the endpoints: "Works live" needs new requests, for an index at least 5.

### Pull request from the site (beta)
Claude Code runs in GitHub Actions of your repository ([ADR 0092](../decisions/0092-pull-requests-from-the-fix-plan.md)).

| Step | Where |
|---|---|
| 1. "Connect GitHub", choose the repositories, then one for the project ([ADR 0102](../decisions/0102-github-app-for-repositories.md)) | Project settings → GitHub |
| 2. Choose the runner, "Create pull request"; it adds `.github/workflows/qopt-fix.yml` | Project settings → GitHub |
| 3. Check the Java version in it and merge | GitHub |
| 4. Secret `ANTHROPIC_API_KEY`, or `CLAUDE_CODE_OAUTH_TOKEN` from `claude setup-token` | repository → Settings → Secrets → Actions |
| 5. "Create pull request", review, merge, deploy | Fix plan, GitHub |
