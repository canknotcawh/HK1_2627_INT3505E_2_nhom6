import { callEndpoint, endpoints, statistics, thresholds } from './load-common.js';

// Stress test: tăng dần tải trên các API đọc công khai để tìm điểm bắt đầu suy giảm.
// Chạy: k6 run performance/stress-api.js
export const options = {
  scenarios: {
    stress: {
      executor: 'ramping-arrival-rate',
      startRate: 10,
      timeUnit: '1s',
      preAllocatedVUs: 200,
      maxVUs: 800,
      stages: [
        { target: 100, duration: '30s' },
        { target: 200, duration: '30s' },
        { target: 400, duration: '30s' },
        { target: 600, duration: '30s' },
        { target: 800, duration: '30s' },
        { target: 1000, duration: '30s' },
      ],
    },
  },
  thresholds,
  summaryTrendStats: statistics,
};

export default function () {
  callEndpoint(endpoints[__ITER % endpoints.length]);
}
