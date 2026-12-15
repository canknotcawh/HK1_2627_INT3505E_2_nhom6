import { check } from 'k6';
import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';

// Phần dùng chung cho stress-api.js và spike-api.js.
// Tùy chọn: BASE_URL (mặc định http://localhost:8080), BOOK_ID, QUERY.
export const baseUrl = (__ENV.BASE_URL || 'http://localhost:8080').replace(/\/$/, '');
const bookId = __ENV.BOOK_ID || 'f9097f08-d67e-55f5-a372-c33e37d5157c';
const query = __ENV.QUERY || 'software';

export const endpoints = [
  { name: 'categories', path: '/api/v1/public/categories' },
  { name: 'search', path: '/api/v1/public/books?q=' + encodeURIComponent(query) },
  { name: 'detail', path: '/api/v1/public/books/' + bookId },
];

export const statistics = ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max', 'count'];

export const thresholds = {
  checks: ['rate==1'],
  http_req_failed: ['rate<0.01'],
  http_req_duration: ['p(95)<2000'],
};

const requestMs = {
  categories: new Trend('categories_ms', true),
  search: new Trend('search_ms', true),
  detail: new Trend('detail_ms', true),
};
const failed = new Counter('request_failed');

/** Gọi một API và ghi độ trễ vào chỉ số của API đó, kèm chỉ số phụ nếu có. */
export function callEndpoint(endpoint, extraTrends = []) {
  const response = http.get(baseUrl + endpoint.path, { tags: { name: endpoint.name } });
  const duration = response.timings.duration;
  requestMs[endpoint.name].add(duration);
  for (const trend of extraTrends) trend.add(duration);
  const ok = check(response, {
    [`${endpoint.name} HTTP 200`]: (r) => r.status === 200,
  });
  if (!ok) failed.add(1);
}
