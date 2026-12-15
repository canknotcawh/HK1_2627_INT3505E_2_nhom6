import { check } from 'k6';
import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';

const api = 'http://127.0.0.1:8080/api/v1';
const devV6 = `${api}/admin/dev-v6`;
const pdf = open('../backend/src/lms/samples/giao-trinh-kiem-thu-phan-mem.pdf', 'b');
const pageNumber = 6;
const candidateCounts = [1, 5, 15, 30];
const samples = 3;
const completed = new Counter('v6_measurements_completed');
const measurement = candidateCounts.map(count => ({
  count,
  request: new Trend(`v6_http_ms_candidates_${count}`, true),
  processing: new Trend(`v6_processing_ms_candidates_${count}`, true),
  fingerprint: new Trend(`v6_fingerprint_ms_candidates_${count}`, true),
}));

export const options = {
  scenarios: {
    v6: { executor: 'shared-iterations', vus: 1, iterations: 1, maxDuration: '10m' },
  },
  setupTimeout: '2m',
  thresholds: {
    checks: ['rate==1'],
    v6_measurements_completed: [`count>=${candidateCounts.length * samples}`],
  },
  summaryTrendStats: ['min', 'med', 'p(95)', 'p(99)', 'max', 'count'],
};

function requireStatus(response, expected, operation) {
  if (response.status !== expected) {
    throw new Error(`${operation}: expected HTTP ${expected}, got ${response.status}`);
  }
}

function postJson(url, data, headers = {}) {
  return http.post(url, JSON.stringify(data), {
    headers: { ...headers, 'Content-Type': 'application/json' },
  });
}

function signIn(email) {
  const response = postJson(`${api}/public/auth/login`, { email, password: __ENV.PREVIEW_PASSWORD });
  requireStatus(response, 200, 'Sign in to CI fixture');
  return { Authorization: `Bearer ${response.json('accessToken')}` };
}

export function setup() {
  const admin = signIn('preview-admin@example.test');
  const reader = signIn('preview-reader-1@example.test');
  const book = postJson(`${api}/admin/books`, {
    title: 'LMS k6 V6 benchmark', language: 'vi', pageCount: 340, totalCopies: 1,
  }, admin);
  requireStatus(book, 201, 'Create V6 benchmark book');
  const bookId = book.json('id');
  const file = http.post(`${api}/admin/books/${bookId}/files`, {
    kind: 'PREVIEW',
    file: http.file(pdf, 'giao-trinh-kiem-thu-phan-mem.pdf', 'application/pdf'),
  }, { headers: admin });
  requireStatus(file, 201, 'Upload V6 benchmark PDF');
  const pdfVersion = file.json('sha256');
  const session = postJson(`${api}/public/books/${bookId}/preview/sessions`, {}, reader);
  requireStatus(session, 201, 'Start reference session');
  const rendered = http.get(`${api}/public/books/${bookId}/preview/pages/${pageNumber}`, {
    headers: { 'X-Preview-Token': session.json('token') },
    responseType: 'none',
    timeout: '60s',
  });
  requireStatus(rendered, 200, 'Render reference page');
  return {
    admin,
    selection: { bookId, pdfVersion, pageNumber },
    knownFingerprint: session.json('fingerprint'),
  };
}

export default function ({ admin, selection, knownFingerprint }) {
  const query = `bookId=${selection.bookId}&pdfVersion=${selection.pdfVersion}&pageNumber=${pageNumber}`;
  const previews = http.get(`${devV6}/previews?${query}`, { headers: admin });
  requireStatus(previews, 200, 'List V6 candidates');
  const initial = previews.json();
  if (initial.length !== 1 || initial[0].sessionId !== knownFingerprint) {
    throw new Error('Expected exactly one known candidate in the isolated fixture');
  }
  const capture = http.get(`${devV6}/previews/${knownFingerprint}?${query}`, {
    headers: admin, responseType: 'binary',
  });
  requireStatus(capture, 200, 'Download known V6 evidence');

  let provisioned = initial.length;
  for (const { count, request, processing, fingerprint } of measurement) {
    while (provisioned < count) {
      const issued = postJson(`${devV6}/previews`, selection, admin);
      requireStatus(issued, 201, 'Add V6 candidate');
      provisioned += 1;
    }

    for (let run = 0; run < samples; run += 1) {
      const response = http.post(`${devV6}/traces?${query}`, capture.body, {
        headers: { ...admin, 'Content-Type': 'image/png' },
        timeout: '2m',
      });
      const result = response.status === 200 ? response.json() : {};
      const measured = check(result, {
        'scored exactly the requested candidate count': value =>
          value.method === 'v6-local-spatial' && Object.keys(value.scores ?? {}).length === count,
        'known session ranks first': value => value.top1 === knownFingerprint,
        'includes V6 timing': value => Number.isFinite(value.elapsedMs) && Number.isFinite(value.durationMs),
      }, { candidates: String(count) });
      if (measured) {
        request.add(response.timings.duration);
        processing.add(result.elapsedMs);
        fingerprint.add(result.durationMs);
        completed.add(1);
      } else {
        console.error(`V6 candidates=${count} run=${run + 1}: HTTP ${response.status}, status=${result.status ?? 'unknown'}`);
      }
    }
  }
}
