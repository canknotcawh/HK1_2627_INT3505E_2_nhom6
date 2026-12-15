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

export const options = {
  scenarios: {
    baseline: {
      executor: 'ramping-arrival-rate',
      startTime: '0s',
      startRate: 5,
      timeUnit: '1s',
      preAllocatedVUs: 50,
      maxVUs: 500,
      stages: [{ target: 5, duration: '30s' }],
    },
    peak: {
      executor: 'ramping-arrival-rate',
      startTime: '30s',
      startRate: 5,
      timeUnit: '1s',
      preAllocatedVUs: 100,
      maxVUs: 500,
      stages: [
        { target: 200, duration: '5s' },
        { target: 200, duration: '45s' },
      ],
    },
    recovery: {
      executor: 'ramping-arrival-rate',
      startTime: '80s',
      startRate: 200,
      timeUnit: '1s',
      preAllocatedVUs: 100,
      maxVUs: 500,
      stages: [
        { target: 5, duration: '5s' },
        { target: 5, duration: '45s' },
      ],
    },
  },
  thresholds,
  summaryTrendStats: statistics,
};

export default function () {
  callEndpoint(endpoints[__ITER % endpoints.length], [phaseMs[execution.scenario.name]]);
}
