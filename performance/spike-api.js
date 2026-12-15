import execution from 'k6/execution';
import { Trend } from 'k6/metrics';
import { callEndpoint, endpoints, statistics, thresholds } from './load-common.js';

// Spike test: tải nền nhỏ, vọt lên rất cao trong thời gian ngắn, rồi trở lại bình thường.
// Chạy: k6 run performance/spike-api.js
// Ba giai đoạn là ba scenario riêng để tách độ trễ lúc nền, lúc đỉnh và lúc hồi phục.
// Giai đoạn đỉnh gồm cả 5 giây tăng tải; giai đoạn hồi phục gồm cả 5 giây giảm tải.
const phaseMs = {
  baseline: new Trend('baseline_ms', true),
  peak: new Trend('peak_ms', true),
  recovery: new Trend('recovery_ms', true),
};

function phaseScenario(startTime, startRate, stages, preAllocatedVUs) {
  return {
    executor: 'ramping-arrival-rate',
    startTime,
    startRate,
    timeUnit: '1s',
    preAllocatedVUs,
    maxVUs: 500,
    stages,
  };
}

export const options = {
  scenarios: {
    baseline: phaseScenario('0s', 5, [{ target: 5, duration: '30s' }], 50),
    peak: phaseScenario('30s', 5, [
      { target: 200, duration: '5s' },
      { target: 200, duration: '45s' },
    ], 100),
    recovery: phaseScenario('80s', 200, [
      { target: 5, duration: '5s' },
      { target: 5, duration: '45s' },
    ], 100),
  },
  thresholds,
  summaryTrendStats: statistics,
};

export default function () {
  callEndpoint(endpoints[__ITER % endpoints.length], [phaseMs[execution.scenario.name]]);
}
