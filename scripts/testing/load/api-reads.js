// Step B17: read endpoints of qopt-api through the reverse proxy with a Bearer token of the Keycloak client
// qopt-scripts (client credentials). Each iteration lists the problems, suggestions and verifications of the seeded
// project (PROJECT_ID). Profile from profiles.js (PROFILE=load|stress). Started by run.sh.
import http from 'k6/http';
import { check } from 'k6';
import { BASE, TREND_STATS, bearer, fetchToken, guards } from './lib.js';
import { PROFILE, scenario } from './profiles.js';

const PROJECT = __ENV.PROJECT_ID;
const ENDPOINTS = ['problems', 'suggestions', 'verifications'];

export const options = {
  scenarios: { reads: scenario() },
  thresholds: guards(ENDPOINTS, PROFILE === 'stress'),
  summaryTrendStats: TREND_STATS,
};

export function setup() {
  return { token: fetchToken() };
}

export default function (data) {
  const headers = { Authorization: bearer(data.token), Accept: 'application/json' };
  for (const name of ENDPOINTS) {
    const res = http.get(`${BASE}/api/v1/projects/${PROJECT}/${name}`, { headers, tags: { endpoint: name } });
    check(res, { [`${name}: 200 with items`]: (r) => r.status === 200 && r.body.includes('"items"') });
  }
}
