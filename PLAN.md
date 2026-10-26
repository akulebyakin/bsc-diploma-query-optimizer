# PLAN

Mirror of the GitHub Project (https://github.com/users/akulebyakin/projects/5). Update both. Dates are proposals; agree them with the supervisor.

## Phase 0 - BA block (due 2026-10-30)
- [x] Template with instructions (Google Doc)
- [x] Filled example for the chosen topic (Google Doc, compact version)
- [x] Diagrams: AS-IS, TO-BE, context, sequence; mockups (`docs/diagrams/`)
- [ ] Interviews (6-8) + consent forms (owner) -> fill 1.1, 2.2, 2.5
- [ ] Short survey (n >= 30) (owner)
- [ ] Hands-on trial of >= 3 analogs (Dexter, Hypersistence Optimizer, Digma), screenshots for Appendix B.6
- [ ] Verify all sources in `docs/literature.md` (open every primary page)
- [ ] Cut main text to 15-20 pages after page setup (A4, margins 25/10/20/20 mm)
- [ ] Insert 7 images, TOC, page numbers; fill AI-use statement truthfully
- [ ] Confirm with supervisor: Bachelor/Master, citation style (IEEE), name spelling, scope, KPI targets
- [ ] Export DOCX `BA_Kulebiakin_Andrei.docx`, send with subject `Diplom [BA] Kulebiakin Andrei`

## Phase 1 - Defense of BA (2026-11-09..17)
- [ ] Slides: title + 8 (map: 1 Intro, 2 Intro, 3 §1.1/2.2, 4 §1.3/1.4, 5 §2.1/2.3, 6 §2.5/2.6, 7 §2.7/2.8, 8 §2.4/2.9)
- [ ] English talk, timed to 5 min (confirm 5 vs 5-7)
- [ ] Q&A preparation: likely committee questions per slide

## Phase 2 - Thesis development (after BA)
Each step: what, why, result, dependencies, done-criterion are in the ADR/issue.
1. [ ] Literature review (wider search; novelty check of the "replay verification for Spring/PostgreSQL" claim)
2. [ ] Problem definition and requirements freeze (Must stories)
3. [ ] System design (components in `docs/diagrams/`, ADRs for agent technique, replay design)
4. [ ] Dataset: >= 3 open-source Spring/Hibernate apps (check licenses), snapshot + workload, defect injection (>= 30 defects) as ground truth
5. [ ] Baselines B1, B2, B3 implemented
6. [ ] MVP: agent -> collector -> analyzer (E1, E2)
7. [ ] Recommenders (index, ORM) (E3)
8. [ ] Verification service: Docker replay, >= 10 runs, CI, verdicts (E4)
9. [ ] Web UI: problem list, comparison view (E5)
10. [ ] Experiments 1-3 + usability study (KPI1-KPI4), analysis with confidence intervals and failure cases
11. [ ] Should/Could stories only if time remains
12. [ ] Reproducibility: README, scripts, seeds, Docker Compose
13. [ ] Thesis writing (structure: Introduction, Problem, Background, Related Work, Methodology, System Design, Implementation, Experimental Setup, Results, Discussion, Limitations, Conclusion, Future Work; follow official EHU guidelines when they differ)
14. [ ] Presentation and defense preparation

## Scope tiers
- **MVP / core thesis:** Must stories (12) - collection with code link, N+1 and full-scan detection, index and ORM recommendations, replay verification with verdict, problem list and comparison view, project token.
- **Extended:** Should stories (10) - sampling, missing-index ranking, query rewrite, LLM assistant, write-overhead report, plans view, live metrics, roles.
- **Nice-to-have:** Could (US5.4 report export).
- **Won't:** US5.5 automatic application of changes.
Cut order when time is short: Could, then US6.1, US3.4, US3.3, then other Should.
