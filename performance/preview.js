import { browser } from 'k6/browser';
import execution from 'k6/execution';
import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';

const api = (__ENV.E2E_API_URL || 'http://127.0.0.1:8080').replace(/\/$/, '') + '/api/v1';
const web = (__ENV.E2E_READER_URL || 'http://127.0.0.1:5173').replace(/\/$/, '');
const readers = Number(__ENV.PREVIEW_VUS || 5);
if (![1, 5].includes(readers)) throw new Error('PREVIEW_VUS must be 1 or 5');
const samplesPerReader = 2;
const stagingReaders = __ENV.PREVIEW_READERS_JSON ? JSON.parse(__ENV.PREVIEW_READERS_JSON) : [];
const completed = new Counter('preview_runs_completed');
const detailReady = new Trend('preview_detail_ready_ms', true);
const sessionRequest = new Trend('preview_session_http_ms', true);
const pageRequest = new Trend('preview_page1_http_ms', true);
const firstPageOnOpen = new Trend('preview_first_page_initial_ms', true);
const secondPageOnOpen = new Trend('preview_second_page_initial_ms', true);
const firstPageOnReopen = new Trend('preview_first_page_reopen_ms', true);
const secondPageOnReopen = new Trend('preview_second_page_reopen_ms', true);

export const options = {
  scenarios: {
    preview: {
      executor: 'per-vu-iterations',
      vus: readers,
      iterations: 1,
      maxDuration: '3m',
      options: { browser: { type: 'chromium' } },
    },
  },
  thresholds: {
    preview_runs_completed: [`count>=${readers * samplesPerReader}`],
  },
  summaryTrendStats: ['min', 'med', 'p(95)', 'p(99)', 'max', 'count'],
};

function samplePdf() {
  const content = page => `BT /F1 24 Tf 72 720 Td (LMS preview - page ${page}) Tj ET\n`;
  const stream = page => `<< /Length ${content(page).length} >>\nstream\n${content(page)}endstream`;
  const page = contents => [
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792]',
    `/Resources << /Font << /F1 7 0 R >> >> /Contents ${contents} 0 R >>`,
  ].join(' ');
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>',
    page(5),
    page(6),
    stream(1),
    stream(2),
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
  ];
  let pdf = '%PDF-1.4\n';
  const offsets = [];
  for (const [index, object] of objects.entries()) {
    offsets.push(pdf.length);
    pdf += `${index + 1} 0 obj\n${object}\nendobj\n`;
  }
  const xref = pdf.length;
  const entries = offsets.map(offset => `${String(offset).padStart(10, '0')} 00000 n \n`).join('');
  return pdf + `xref\n0 ${objects.length + 1}\n0000000000 65535 f \n${entries}`
    + `trailer\n<< /Root 1 0 R /Size ${objects.length + 1} >>\nstartxref\n${xref}\n%%EOF\n`;
}

function requireStatus(response, expected, operation) {
  if (response.status !== expected) {
    throw new Error(`${operation}: expected HTTP ${expected}, got ${response.status}`);
  }
}

export function setup() {
  if (__ENV.PREVIEW_BOOK_ID) {
    if (!Array.isArray(stagingReaders) || stagingReaders.length < readers
        || stagingReaders.some(reader => !reader?.email?.trim() || !reader?.password)
        || new Set(stagingReaders.map(reader => reader.email.trim().toLowerCase())).size !== stagingReaders.length) {
      throw new Error(`Set PREVIEW_READERS_JSON to at least ${readers} distinct reader accounts with email and password`);
    }
    return { bookId: __ENV.PREVIEW_BOOK_ID };
  }
  if (!/^http:\/\/(localhost|127\.0\.0\.1)(:\d+)?\/api\/v1$/.test(api)) {
    throw new Error('Set PREVIEW_BOOK_ID for a remote environment; automatic fixture creation requires a loopback API');
  }
  const json = { 'Content-Type': 'application/json' };
  const login = http.post(`${api}/public/auth/login`, JSON.stringify({
    email: 'preview-admin@example.test',
    password: __ENV.PREVIEW_PASSWORD,
  }), { headers: json });
  requireStatus(login, 200, 'Admin login');
  const { accessToken, user } = login.json();
  if (!accessToken || user?.role !== 'ADMIN') {
    throw new Error('Admin login did not return an admin access token');
  }
  const authorization = `Bearer ${accessToken}`;
  const auth = { Authorization: authorization };
  const identity = http.get(`${api}/users/me`, { headers: auth });
  requireStatus(identity, 200, 'Validate admin access token');
  const book = http.post(`${api}/admin/books`, JSON.stringify({
    title: 'LMS k6 preview fixture', language: 'vi', pageCount: 2, totalCopies: 1,
  }), { headers: { Authorization: authorization, 'Content-Type': 'application/json' } });
  requireStatus(book, 201, 'Create preview book');
  const bookId = book.json('id');
  const upload = http.post(`${api}/admin/books/${bookId}/files`, {
    kind: 'PREVIEW',
    file: http.file(samplePdf(), 'preview.pdf', 'application/pdf'),
  }, { headers: auth });
  requireStatus(upload, 201, 'Upload preview PDF');
  return { bookId };
}

async function waitForRenderedPage(page, number) {
  await page.waitForFunction(pageNumber => {
    const image = document.querySelector(`dialog[open] img[alt="Trang ${pageNumber} của bản đọc thử"]`);
    return image?.complete && image.naturalWidth > 0 && image.getBoundingClientRect().height > 0;
  }, { timeout: 90000 }, number);
}

export default async function ({ bookId }) {
  const vu = execution.vu.idInTest;
  const reader = __ENV.PREVIEW_BOOK_ID ? stagingReaders[vu - 1] : {
    email: `preview-reader-${vu}@example.test`,
    password: __ENV.PREVIEW_PASSWORD,
  };
  const page = await browser.newPage();
  try {
    await page.goto(`${web}/login`);
    await page.locator('input[type=email]').fill(reader.email);
    await page.locator('input[type=password]').fill(reader.password);
    await Promise.all([
      page.waitForURL(`${web}/dashboard`),
      page.locator('form button[type=submit]').click(),
    ]);
    const navigationStart = Date.now();
    await page.goto(`${web}/books/${bookId}`);
    const openPreview = page.getByRole('button', { name: 'Đọc thử', exact: true });

    await page.waitForFunction(() => [...document.querySelectorAll('button')]
      .some(button => button.textContent.trim() === 'Đọc thử' && !button.disabled));
    detailReady.add(Date.now() - navigationStart);
    for (let sample = 0; sample < samplesPerReader; sample += 1) {
      // Reopening creates a new reading session. The backend can reuse canonical page renders.
      const firstPage = sample === 0 ? firstPageOnOpen : firstPageOnReopen;
      const secondPage = sample === 0 ? secondPageOnOpen : secondPageOnReopen;

      await openPreview.waitFor({ state: 'visible' });
      let started = Date.now();
      await openPreview.click();
      await waitForRenderedPage(page, 1);
      firstPage.add(Date.now() - started);
      const timing = await page.evaluate(() => {
        const resources = performance.getEntriesByType('resource');
        const duration = suffix => resources.filter(item => item.name.endsWith(suffix)).at(-1)?.duration;
        return [duration('/preview/sessions'), duration('/preview/pages/1')];
      });
      if (timing[0] != null) sessionRequest.add(timing[0]);
      if (timing[1] != null) pageRequest.add(timing[1]);

      started = Date.now();
      await page.evaluate(() => {
        const viewport = document.querySelector('dialog[open] .book-preview-dialog__pdf-scroll');
        viewport.scrollTop = viewport.scrollHeight;
      });
      await waitForRenderedPage(page, 2);
      secondPage.add(Date.now() - started);

      await page.getByRole('button', { name: 'Đóng preview', exact: true }).click();
      completed.add(1);
    }
  } finally {
    await page.close();
  }
}
