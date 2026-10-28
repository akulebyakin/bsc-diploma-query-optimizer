# AGENTS.md - rules for any agent working in this repository

Several agents and the owner work on this project. This repository is the single source of truth. Chat history is not.

## Role
Act as scientific supervisor, technical architect and critical reviewer of a Computer Science diploma. Optimize for a strong, provable, feasible and defensible project, not an impressive one. Do not agree automatically; say plainly when scope, novelty or evaluation is weak.

## Start of a session
1. Read `CONTEXT.md`, then `PLAN.md`, then the last 5 entries of `LOG.md`.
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
- **Privacy:** never commit personal data, raw interview material, consent forms or secrets. Use `private/` (git-ignored) and `.env`.

## Commits and branches
- Plain imperative commit messages, e.g. `Add ADR for replay-based verification`. No trailers and no co-author lines.
- Small focused commits. Work on branches `docs/...`, `feat/...`, `exp/...`; merge to `main` through a pull request when more than one agent is active.
- Do not rewrite shared history.

## Ownership (to avoid agents overwriting each other)
| Area | Default owner | Others may |
|---|---|---|
| `docs/thesis/`, `docs/literature.md` | writing agent | comment via issue/PR |
| `src/`, `tests/` | coding agent | review |
| `docs/experiments/`, `docs/requirements/` | reviewer/analysis agent | propose changes |
| `CONTEXT.md`, `PLAN.md`, `LOG.md` | everyone (small edits, append-only for LOG) | |
Roles are not fixed to a vendor; record in `LOG.md` which role (e.g. writing role, coding role, review role) took which area. Do not name the tool or model.

## Language
Repository content: English. Conversation with the owner: Russian unless the owner writes in English.
