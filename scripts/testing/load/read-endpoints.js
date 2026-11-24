// Load test of the main read endpoints of the platform API (issue #121). Run by scripts/testing/load/run.sh against a
// local platform with the demo data; not part of CI. The thresholds below are conservative guards for this local
// setup, not performance requirements (AGENTS.md: targets stay proposals until measured).
import http from 'k6/http';
import { check } from 'k6';
import encoding from 'k6/encoding';

const BASE = __ENV.BASE_URL;
const AUTH = 'Basic ' + encoding.b64encode(`${__ENV.ADMIN_USER}:${__ENV.ADMIN_PASSWORD}`);
const PROJECTS = __ENV.PROJECT_IDS.split(',');
const PATHS = ['problems', 'recommendations', 'analysis'];
// a demo project without an analysis answers 404 "no analysis yet" (documented); only for that endpoint it is not a failure
const ANALYSIS_STATUSES = http.expectedStatuses(200, 404);

export const options = {
  scenarios: {
    readers: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '15s', target: 10 },
        { duration: '60s', target: 10 },
        { duration: '10s', target: 0 },
      ],
      gracefulRampDown: '5s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    'http_req_duration{endpoint:problems}': ['p(95)<1000'],
    'http_req_duration{endpoint:recommendations}': ['p(95)<1000'],
    'http_req_duration{endpoint:analysis}': ['p(95)<1000'],
    checks: ['rate>0.99'],
  },
  summaryTrendStats: ['min', 'med', 'avg', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

export default function () {
  const project = PROJECTS[Math.floor(Math.random() * PROJECTS.length)];
  for (const path of PATHS) {
    const res = http.get(`${BASE}/api/v1/projects/${project}/${path}`, {
      headers: { Authorization: AUTH, Accept: 'application/json' },
      tags: { endpoint: path },
      responseCallback: path === 'analysis' ? ANALYSIS_STATUSES : http.expectedStatuses(200),
    });
    check(res, {
      [`${path}: 200 or documented 404`]: (r) => r.status === 200 || (path === 'analysis' && r.status === 404),
    });
  }
}
