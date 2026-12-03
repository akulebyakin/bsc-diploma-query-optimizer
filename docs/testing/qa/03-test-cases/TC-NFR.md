# TC-NFR: Performance and dependencies

Format and field meanings: [index](index.md). "Automated by" names the test that runs the case on every CI run;
"Last result" is the result in cycle 2 (05-execution-report.md); "Cycle 0" is the result in the recorded
PetClinic run of 2026-11-27, only where its report shows it.

## TC-NFR-01 Ingest and API reads stay within the guards at 20 virtual users

| Field | Value |
|---|---|
| Priority | P3 |
| Smoke | no |
| Type | positive |
| Technique | EP |
| Requirements | NFR2 |
| Risks | R14 |
| Expected result from | `scripts/testing/load/lib.js` guards (error rate < 1 %, p95 < 1000 ms; local guards, not requirements) |
| Automated by | `scripts/testing/load/run.sh`; `scripts/testing/load/api-reads.js`; `scripts/testing/load/ingest.js` |
| Cycle 0 | - |
| Last result | NOT EXECUTED |
| Evidence | k6 not rerun in this work (about one hour with the stress phases); the last run, 2026-11-25, passed its guards ([`../../load/README.md`](../../load/README.md) section 1) |

**Preconditions:** Compose stack, virtual threads on, 20 VUs.

**Steps:**
1. Run `scripts/testing/load/run.sh` (phases reads and ingest).

**Expected result:** Both phases pass their guards (k6 exit 0).

## TC-NFR-02 No HIGH or CRITICAL vulnerability with a fix in the built images

| Field | Value |
|---|---|
| Priority | P2 |
| Smoke | no |
| Type | negative |
| Technique | error guessing |
| Requirements | NFR5 |
| Risks | R15 |
| Expected result from | NFR5; ADR 0024 (Trivy gate) |
| Automated by | `scripts/ci/scan-images.sh`; `.github/workflows/ci.yml` (job image-scan) |
| Cycle 0 | - |
| Last result | FAIL |
| Evidence | DEF-21: Trivy on the images of main (cycle 1) and of this branch (cycle 2): HIGH findings with a fix in all 5 images |

**Preconditions:** Five images built from the commit.

**Steps:**
1. Run Trivy on each image (`scripts/ci/scan-images.sh`).

**Expected result:** 0 HIGH or CRITICAL findings that have a fix, except entries in `.trivyignore.yaml` with reason and expiry.
