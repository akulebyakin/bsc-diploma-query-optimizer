// Step B17: POST /api/v1/ingest/batches through the reverse proxy with the key of a project created through SQL
// (INGEST_KEY). Each iteration sends the four PetClinic batches of the system test (117 statements), as a collector
// of one application would. Profile from profiles.js (PROFILE=load|stress). Started by run.sh.
import http from 'k6/http';
import { check } from 'k6';
import exec from 'k6/execution';
import { BASE, TREND_STATS, guards, spikeBatches } from './lib.js';
import { PROFILE, scenario } from './profiles.js';

const KEY = __ENV.INGEST_KEY;

export const options = {
  scenarios: { ingest: scenario() },
  thresholds: guards(['ingest'], PROFILE === 'stress'),
  summaryTrendStats: TREND_STATS,
};

export default function () {
  const params = {
    headers: { Authorization: `Bearer ${KEY}`, 'Content-Type': 'application/json' },
    tags: { endpoint: 'ingest' },
  };
  const suffix = `${exec.vu.idInTest}-${exec.vu.iterationInScenario}`;
  for (const body of spikeBatches(suffix)) {
    const res = http.post(`${BASE}/api/v1/ingest/batches`, body, params);
    check(res, { 'ingest: 202': (r) => r.status === 202 });
  }
}

