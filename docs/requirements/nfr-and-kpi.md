# KPIs and non-functional requirements

All values are **proposals** to be checked in a pilot. KPI2 and KPI3 definitions changed 2026-10-28 by ADR 0006 (refines the BA-block wording; BA text unchanged). Reference machine: to be described (e.g. 4 vCPU, 16 GB RAM). NFR1 limit set to the BA-block value of 15% by the owner on 2026-12-27; 5% and 3% stay as the internal target.

## KPIs
| KPI | Definition | Baseline | Target | Verification |
|---|---|---|---|---|
| KPI1 | Detection quality: precision TP/(TP+FP), recall TP/(TP+FN) of detected inefficient statements | B1 manual top 10 | Recall >= 0.90, precision >= 0.80, F1 above B1 | Exp.1: 3 apps, >= 30 injected defects |
| KPI2 | Median speedup of accepted recommendations; speedup of one recommendation = geometric mean run time before / after (>= 10 runs per variant, 95% Welch interval on log times, ADR 0006) | B2, B3 without verification | Median >= 2x (reference: 2x median for manual fixes in Rails, another stack [Yang ICSE18]) | Exp.2 |
| KPI3 | Harmful share: recommended changes that are harmful in an independent replay (95% CI lower bound of the after/before ratio of geometric means > 1.05, ADR 0006) / all shown | B2, B3 without verification | <= 5% for the platform | Exp.3, independent replay with new runs |
| KPI4 | Finding the code: developers find the class and method behind a slow request with the platform, and rate its usability | Manual search with logs and pg_stat_statements (not measured) | >= 4 of 5 developers find the code without help; SUS >= 68 | Usability test, 5 developers, tasks T1-T5 (owner, 2026-12-27: no comparison without the platform) |

## NFR
| ID | Category | Requirement | Indicator and value | Method |
|---|---|---|---|---|
| NFR1 | Performance | Agent must not slow the target noticeably | p95 latency up <= 15% (BA block, thesis); internal target: p95 up <= 5%, CPU up <= 3%; 200 req/s | Load test with/without agent, >= 10 runs, 95% CI; [result](../experiments/collector-overhead/README.md) |
| NFR2 | Performance | Results soon after collection; verification in acceptable time | Problems for 100,000 statements visible within 60 s; 10 runs per variant on a snapshot <= 1 GB within 15 min | Timed tests on reference machine |
| NFR3 | Measurement validity | Statistically sound verdicts | >= 10 runs per variant; 95% interval; verdict rule of ADR 0006 as amended by ADR 0074 | Automated unit test of the pure verdict module with synthetic runs of known effect (interval coverage, verdicts) |
| NFR4 | Privacy | Raw parameter values do not leave the application by default | 0 raw values in metadata DB for 100% of test statements | Automated scan after test suite |
| NFR5 | Security | Authenticated access, protected transport | 100% endpoints need token or role; TLS >= 1.2; no high-severity dependency finding | Integration tests; dependency check in CI |
| NFR6 | Availability | Platform available; agent fails safe | >= 99% in a 30-day pilot; 0 agent exceptions reach application code in fault injection | Uptime check; fault injection |
| NFR7 | Usability, accessibility | Usable without training; WCAG 2.1 AA | SUS >= 68; >= 80% find code behind the most expensive statement unaided; 0 critical WCAG violations on 3 main screens | Usability test (>= 5 developers); automated a11y check |

## Legal and ethical (summary of BA section 2.8)
- Deployed by the user organization on its own infrastructure (confirm with supervisor); parameters masked in the agent (GDPR data minimization / protection by design). Verify article numbers against the official text.
- Interviews: informed consent, anonymization, recordings only with permission, material kept out of the repository (`private/`).
- LLM module off by default, sends masked statements, plans and schema only; local model allowed.
- Dependency licenses recorded; avoid copyleft for the agent; check licenses of experimental apps.
