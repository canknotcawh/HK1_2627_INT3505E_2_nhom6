import execution from 'k6/execution';
import { Trend } from 'k6/metrics';
import { callEndpoint, endpoints, statistics, thresholds } from './load-common.js';

// Đo độ trễ theo từng mức tải cố định để tìm mức máy chủ bắt đầu chậm.
// Mỗi mức chạy 20 giây, nối tiếp nhau, và ghi vào một chỉ số riêng (level_<rps>_ms).
// Chạy: k6 run performance/stress-levels.js
const levels = [20, 50, 100, 150, 200, 300, 400, 500, 600];
const secondsPerLevel = 20;

const scenarios = {};
const levelMs = {};
levels.forEach((rps, index) => {
  const name = `level_${rps}`;
  scenarios[name] = {
    executor: 'constant-arrival-rate',
    startTime: `${index * secondsPerLevel}s`,
    rate: rps,
    timeUnit: '1s',
    duration: `${secondsPerLevel}s`,
    preAllocatedVUs: 100,
    maxVUs: 300,
  };
  levelMs[name] = new Trend(`level_${rps}_ms`, true);
});

export const options = {
  scenarios,
  thresholds,
  summaryTrendStats: statistics,
};

export default function () {
  callEndpoint(endpoints[__ITER % endpoints.length], [levelMs[execution.scenario.name]]);
}
