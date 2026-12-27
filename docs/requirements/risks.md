# Risks

P = probability, I = impact (L/M/H). Sorted by exposure. Top three are presented at the defense.

| ID | Risk | P | I | Mitigation |
|---|---|---|---|---|
| R1 | Scope too large for one developer in the available time | H | H | MoSCoW cut order (see PLAN.md); Must stories first; LLM module and live metrics cut first; checkpoint with supervisor every two weeks |
| R2 | Replay on a copy does not reflect production (workload, volume, concurrency) | M | H | Verdicts are evidence, not guarantee; show snapshot size and workload source; warn when snapshot smaller than production; nothing is applied without a person |
| R3 | Measurement noise on shared hardware | H | M | >= 10 runs, warm-up, CI, "inconclusive" for noisy baselines; fixed container resources |
| R4 | Agent adds overhead or destabilizes the target application | M | H | Sampling, thresholds, fail-open, off switch, overhead test (NFR1 [measured: 15% met, target 5% for p95 met, 3% for CPU not](../experiments/collector-overhead/README.md); NFR6), limited version support |
| R5 | No industrial application; open-source apps with injected defects limit external validity | M | M | >= 3 apps from different domains; state the limitation; try to arrange one pilot with a real team |
| R6 | LLM output varies; API cost/availability changes | M | M | LLM output is only a candidate and a baseline; fix and log model version and temperature; cache; budget limit; local model fallback |
| R7 | Personal data leak through SQL parameters or snapshots | L | H | Masking by default, anonymized snapshots, automated scan (NFR4) |

## Assumptions and constraints
- A1 BA block due 2026-10-30, defense 2026-11-09..17; implementation schedule to be agreed.
- A2 A representative workload can be captured in test/staging and replayed.
- A3 A snapshot with anonymized or synthetic data of realistic size and distribution is available.
- A4 One developer, local hardware and Docker, no paid cloud; limited LLM API budget (to be stated).
- A5 At least three permissively licensed open-source Spring/Hibernate apps can be modified (PetClinic was used in Chen ICSE14); check each license.

## What a reviewer may criticize (self-review list)
- Novelty is unverified; literature search limited so far.
- KPI targets are not backed by a pilot.
- Injected defects may favor the detector (construct validity); use defects taken from real issue trackers where possible.
- Replay fidelity (R2) and noise (R3).
- Personas and pain points are hypothetical until interviews are done.
