import { check, sleep } from 'k6';
import execution from 'k6/execution';
import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';
import { accounts, api, previewBookId, requireStatus, signIn, stats, write } from './staging-common.js';

const mode = __ENV.STAGING_API_MODE || 'catalog';
const vus = Number(__ENV.STAGING_PERF_VUS || 1);
if (!['catalog', 'loans'].includes(mode) || ![1, 5].includes(vus)) {
  throw new Error('Choose catalog or loans and 1 or 5 VUs');
}
const repeats = 3;
const completed = new Counter('staging_api_cycles');
const catalog = new Trend('catalog_ms', true);
const search = new Trend('catalog_search_ms', true);
const detail = new Trend('catalog_detail_ms', true);
const borrow = new Trend('borrow_ms', true);
const returnRequest = new Trend('return_request_ms', true);
const approveReturn = new Trend('approve_return_ms', true);

export const options = {
  scenarios: { workload: { executor: 'per-vu-iterations', vus, iterations: repeats, maxDuration: '4m' } },
  thresholds: { checks: ['rate==1'], staging_api_cycles: [`count>=${vus * repeats}`] },
  summaryTrendStats: stats,
};

export function setup() {
  if (mode === 'catalog') return {};
  const seed = accounts();
  if (seed.READERS?.length < vus || !seed.READERS) throw new Error('Missing dedicated readers');
  const admin = signIn(seed.ADMIN);
  const readers = seed.READERS.slice(0, vus).map(signIn);
  const { id } = requireStatus(write('POST', '/admin/books', {
    title: `k6 Staging Loan Fixture ${Date.now()}`, language: 'vi', totalCopies: vus, pageCount: 1,
  }, admin), 201, 'Create isolated loan fixture');
  return { admin, readers, id };
}

function measure(response, expected, trend, description) {
  trend.add(response.timings.duration);
  return check(response, { [description]: value => value.status === expected });
}

export default function ({ admin, readers, id }) {
  if (mode === 'catalog') {
    const listOk = measure(http.get(api + '/public/categories'), 200, catalog, 'categories returned');
    const searchOk = measure(http.get(api + '/public/books?q=' + encodeURIComponent('kiểm thử phần mềm')),
      200, search, 'search returned');
    const detailOk = measure(http.get(api + '/public/books/' + previewBookId),
      200, detail, 'book detail returned');
    if (listOk && searchOk && detailOk) completed.add(1);
  } else {
    const reader = readers[execution.vu.idInTest - 1];
    const started = write('POST', '/users/me/loans', { bookId: id }, reader);
    if (measure(started, 201, borrow, 'loan created')) {
      const loan = started.json('id');
      let requested = false;
      try {
        requested = measure(write('PUT', `/users/me/loans/${loan}/return-request`, undefined, reader),
          200, returnRequest, 'return requested');
      } finally {
        const returned = measure(write('PATCH', `/admin/loans/${loan}`, { status: 'RETURNED' }, admin),
          200, approveReturn, 'return approved');
        if (requested && returned) completed.add(1);
      }
    }
  }
  sleep(1);
}

export function teardown({ id, admin }) {
  if (id) requireStatus(write('PATCH', '/admin/books/' + id, { status: 'RETIRED' }, admin),
    200, 'Retire isolated loan fixture');
}
