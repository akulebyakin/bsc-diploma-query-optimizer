// Load profiles of step B17 (docs/testing/load/README.md), the same for every target and both thread modes.
//   load:   0 -> LOAD_VUS virtual users in 30 s, LOAD_VUS for LOAD_SECONDS, down in 10 s; closed model, no think
//           time, so the number of requests in flight equals the number of virtual users.
//   stress: +STRESS_STEP virtual users every STRESS_STEP_SECONDS up to STRESS_MAX_VUS; the run is aborted 20 s after
//           a guard breaks (abortOnFail). The guards of k6 are cumulative; analyze-stress.py finds the first window
//           in which the guard broke from the time series.
const int = (name, fallback) => parseInt(__ENV[name] || `${fallback}`, 10);

export const PROFILE = __ENV.PROFILE || 'load';

export function scenario() {
  if (PROFILE === 'stress') {
    const step = int('STRESS_STEP', 20);
    const seconds = int('STRESS_STEP_SECONDS', 20);
    const max = int('STRESS_MAX_VUS', 400);
    const stages = [];
    for (let vus = step; vus <= max; vus += step) {
      stages.push({ duration: '2s', target: vus }, { duration: `${seconds - 2}s`, target: vus });
    }
    return { executor: 'ramping-vus', startVUs: 0, stages, gracefulRampDown: '5s', gracefulStop: '5s' };
  }
  const vus = int('LOAD_VUS', 20);
  return {
    executor: 'ramping-vus',
    startVUs: 0,
    stages: [
      { duration: '30s', target: vus },
      { duration: `${int('LOAD_SECONDS', 120)}s`, target: vus },
      { duration: '10s', target: 0 },
    ],
    gracefulRampDown: '5s',
  };
}
