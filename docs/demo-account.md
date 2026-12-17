# Demo account for experts

The platform runs at https://qopt.kulebiakin.com. Experts who review the project use one shared account that sees a
synthetic data set. This page says how to use it and what it can and cannot show. Deployment details are in
[`backend/deployment.md`](backend/deployment.md), section 11.10.

## Account

| | |
|---|---|
| Sign-in | https://qopt.kulebiakin.com, button "Sign in" (Keycloak page `qopt-auth.kulebiakin.com`) |
| E-mail | `demo@qopt.kulebiakin.com` |
| Password | sent by the owner to each expert privately; it is never written in this repository |
| Roles | `DEVELOPER`, `TECH_LEAD`, `DBA` (no `ADMINISTRATOR`: no users, no project registration, no keys) |

The account is shared. A decision on a suggestion made by one expert is seen by the next one.

## What to open

| Project | What it shows |
|---|---|
| `petclinic-demo` | Three problems (two N+1, one full table scan; one N+1 is no longer detected), problem details with the evidence, suggestions, two finished verifications with a verdict |
| `orders-service` | Two open problems (N+1, full table scan); verifications in the states queued, failed and refused |
| `empty-project` | The state "no queries yet" with the connection steps |
| `live-demo` | The "Live ingest" card fed every 10 s by synthetic traffic ([`realtime/README.md`](realtime/README.md), section 7), while it runs |

The problem list shows the last 24 hours by default. When that period is empty it offers "Show the last 30 days".

## Limits

- **Every figure is made up** ([`database/test-data.md`](database/test-data.md)). Nothing on these pages is a
  measurement or a result of the thesis.
- **No database copy exists on the server**, so a new verification fails. The stored verifications can be opened.
- The user list contains six fictional users (`example.org`); they have no Keycloak account.
- The synthetic set is dated 2026-11-20 and 2026-11-21. Without a refresh its problems leave the 24-hour list after a
  day and the 30-day list after 2026-12-20 (below).

## Before a review: refresh the dates

[`scripts/demo/refresh-demo-dates.sql`](../scripts/demo/refresh-demo-dates.sql) moves the batches, statements, analysis
runs and detection times of `petclinic-demo` and `orders-service` forward by one interval, so that the newest analysis
run finished one hour ago. Users, projects, snapshots, suggestions, verifications, assistant answers and the audit log
are not touched, so actions of experts are never re-dated. It refuses to run if a named project is missing and never
moves a row into the future. Run it as `app_admin` on the server, for example through the PostgreSQL container of the Coolify resource (the
password is the Coolify variable `QOPT_DB_ADMIN_PASSWORD`; it is not printed):

```bash
docker exec -i -e PGPASSWORD="$QOPT_DB_ADMIN_PASSWORD" <postgres container> \
  psql -X -v ON_ERROR_STOP=1 -h localhost -U app_admin -d qopt < scripts/demo/refresh-demo-dates.sql
```

It prints, per project, the open problems and how many of them fall into the last 24 hours. The check in
`docs/database/run_all.sh` (CI job `database-scripts`) runs it on a fresh database loaded with the synthetic set and
fails unless `petclinic-demo` shows its two open problems in the last 24 hours.
