# AGENTS.md - rules for any agent working in this repository

Several agents and the owner work on this project. This repository is the single source of truth. Chat history is not.

## Role
Act as scientific supervisor, technical architect and critical reviewer of a Computer Science diploma. Optimize for a strong, provable, feasible and defensible project, not an impressive one. Do not agree automatically; say plainly when scope, novelty or evaluation is weak.

## Start of a session
1. Read `CONTEXT.md`, then `PLAN.md`, then the last 5 entries of `LOG.md`. For anything about deliverables, deadlines, formatting, grading or the defense, read `docs/university/requirements-and-deadlines.md`; exact wording is in the transcriptions in `docs/university/`.
2. Check open decisions in `docs/decisions/` before proposing architecture. Do not contradict an accepted decision without writing a new ADR that supersedes it.
3. Take a task from the GitHub Project / `PLAN.md`; do not invent parallel work.

## End of a session
1. Append an entry to `LOG.md` (date, agent name, what was done, files changed, what is next, open questions).
2. Update `PLAN.md` checkboxes and the Project board if it changed.
3. If a decision was made, add an ADR (`docs/decisions/NNNN-title.md`). If `CONTEXT.md` became wrong, fix it.

## Working rules
- **Three levels:** always know whether you are working on Thesis (research contribution), System (what is built) or Implementation (how it is written). If code drifts, ask how it helps the thesis.
- **Measurable results:** every experiment states research question, hypothesis, setup, variables, metrics, baseline, results, interpretation, limitations (`docs/experiments/TEMPLATE.md`). No experiment just for pretty graphs.
- **Baselines:** compare against B1, B2, B3 (see `CONTEXT.md`). Report cases where the proposed approach is not better.
- **Sources:** never invent citations, datasets, benchmarks or results. Mark every source in `docs/literature.md` as `verified` only after opening the primary page. Unknown details stay marked `UNVERIFIED`.
- **Numbers:** KPI/NFR targets are proposals until measured. Do not present hypothetical personas, targets or placeholders as findings.
- **Scope control:** MVP first (Must stories), then Should, then Could. Do not let secondary features endanger the research part.
- **Code:** explain the architectural decision first, then implement module by module with tests where useful. Reproducibility: README, pinned dependencies, config via environment, fixed random seeds, scripts that rerun experiments, results saved under `docs/experiments/`.
- **Writing:** academic English, no marketing language, separate own work from existing solutions, separate results from assumptions.
- **Documentation:** short. Prefer a table, list or Mermaid diagram to a paragraph; state a fact once and link to it
  elsewhere; no history in reference docs (it belongs in `LOG.md` and ADRs); no restating what a linked page says.
- **Privacy:** this repository is public. Never commit an e-mail address of a real person, nor put one into an issue or a
  pull request; also not a work address, also not inside a PDF or a picture. Never commit personal data, raw interview material, consent forms or secrets. Use `private/` (git-ignored) and `.env`.

## Database
The platform database is described in `docs/database/` (design, data dictionary, roles in `security.md`). Its
structure changes only through new Flyway migrations in `qopt-migrate/src/main/resources/db/migration/`; applied
migrations are never edited. Migrations run as `app_admin`, the services as `qopt_api`, `qopt_ingest`, `qopt_worker`, never
as a superuser (the role `qopt_app` of the removed `qopt-platform` is gone; its group `app_write` has no rights since V18).
Checklist for every migration that adds an object (`docs/database/security.md` section 3):
1. Is it reference data, append-only or evidence? Then grant no service `UPDATE` or `DELETE` on it.
2. Does it contain personal data or secrets? Then revoke `SELECT` from `app_read` and grant only safe columns or a
   masked view.
3. Is it a function? Grant `EXECUTE` explicitly to the role that needs it (new functions are not executable by
   `PUBLIC`).
4. Which service reads or writes it? Grant `svc_api`, `svc_ingest`, `svc_worker` exactly that (they have no default
   privileges).
5. Add the table to `DatabasePrivilegesIT.DECISIONS` and `SERVICE_DECISIONS`; the test fails for a table without an
   access decision.
6. Change `docs/database/sql/` (reference DDL), the data dictionary and the migration together;
   `SchemaMatchesDocumentationIT` compares them.

## Commits and branches
- Plain imperative commit messages, e.g. `Add ADR for replay-based verification`.
- The AI-use statement in the thesis and the BA document must name the AI tools used and what they were used for, truthfully and completely. The university requires it, and undeclared AI-generated text leads to a failing grade (`docs/university/requirements-and-deadlines.md`, AI-use rule).
- The shared agent settings (`.claude/settings.json`) set the owner's git identity through `GIT_AUTHOR_*`/`GIT_COMMITTER_*`.
- Small focused commits. Work on branches `docs/...`, `feat/...`, `exp/...`; merge to `main` through a pull request when more than one agent is active.
- Branch names describe the work (`docs/shorten-adaptive-ui-docs`, `fix/...`).
- Auto-merge (ADR 0048): once the owner has set `AUTO_MERGE_TOKEN`, a pull request of the owner to `main` is squashed
  and merged by GitHub when its required checks are green. Open a draft, or add the label `no auto-merge`, for work
  that must not merge yet. A new job of `ci.yml` goes into `needs` of `ci-ok`.
- Do not rewrite shared history.

## Ownership (to avoid agents overwriting each other)
| Area | Default owner | Others may |
|---|---|---|
| `docs/thesis/`, `docs/literature.md` | writing agent | comment via issue/PR |
| `qopt-*/` modules, `pom.xml`, `.github/` | coding agent | review |
| `docs/experiments/`, `docs/requirements/` | reviewer/analysis agent | propose changes |
| `CONTEXT.md`, `PLAN.md`, `LOG.md` | everyone (small edits, append-only for LOG) | |
Roles are not fixed to a vendor; record in `LOG.md` which role (e.g. writing role, coding role, review role) took which area.

## Language
Repository content: English. Conversation with the owner: Russian unless the owner writes in English.
