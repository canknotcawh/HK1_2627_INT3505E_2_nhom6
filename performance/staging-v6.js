import { browser } from 'k6/browser';
import { check } from 'k6';
import encoding from 'k6/encoding';
import http from 'k6/http';
import { Counter, Trend } from 'k6/metrics';
import { accounts, api, previewBookId, requireStatus, signIn, stats, write } from './staging-common.js';

const completed = new Counter('staging_v6_completed');
const scored = new Counter('staging_v6_scored');
const fullHttp = new Trend('staging_v6_full_image_http_ms', true);
const cropHttp = new Trend('staging_v6_cropped_image_http_ms', true);
const completePipeline = new Trend('staging_v6_full_pipeline_http_ms', true);
const scoring = new Trend('staging_v6_fingerprint_ms', true);

export const options = {
  scenarios: { v6: { executor: 'shared-iterations', vus: 1, iterations: 1, maxDuration: '8m',
    options: { browser: { type: 'chromium' } } } },
  thresholds: {
    checks: ['rate==1'],
    staging_v6_completed: ['count>=6'],
    staging_v6_scored: ['count>0'],
  },
  summaryTrendStats: stats,
};

export default async function () {
  const fixture = accounts();
  const admin = signIn(fixture.ADMIN);
  const reader = signIn(fixture.READERS[0]);
  const path = `/public/books/${previewBookId}/preview`;
  const session = requireStatus(write('POST', path + '/sessions', {}, reader), 201, 'Open staging PDF preview');
  const image = http.get(api + path + '/pages/2', {
    headers: { 'X-Preview-Token': session.token }, responseType: 'binary', timeout: '90s',
  });
  if (image.status !== 200) throw new Error(`Could not render fixture page: HTTP ${image.status}`);

  const page = await browser.newPage();
  let cropped;
  try {
    const document = `<body style="margin:0"><img style="width:860px;display:block" src="data:image/png;base64,${encoding.b64encode(image.body)}"></body>`;
    await page.goto('data:text/html,' + encodeURIComponent(document), { waitUntil: 'load' });
    cropped = await page.screenshot({ type: 'jpeg', quality: 88, clip: { x: 90, y: 90, width: 540, height: 430 } });
  } finally {
    await page.close();
  }

  for (const sample of [
    { name: 'full', data: image.body, mime: 'image/png', trend: fullHttp },
    { name: 'cropped', data: cropped, mime: 'image/jpeg', trend: cropHttp },
  ]) {
    for (let repeat = 1; repeat <= 3; repeat += 1) {
      const result = http.post(api + '/admin/v6-leak-checks', sample.data, {
        headers: { ...admin, 'Content-Type': sample.mime }, timeout: '2m',
      });
      const data = result.status === 200 ? result.json() : {};
      sample.trend.add(result.timings.duration);
      if (check(result, { 'trace API returned HTTP 200': response => response.status === 200 })) {
        completed.add(1);
      }
      const fingerprintScored = data.method === 'v6-local-spatial';
      scored.add(fingerprintScored ? 1 : 0);
      if (fingerprintScored) {
        completePipeline.add(result.timings.duration);
        if (Number.isFinite(data.durationMs)) scoring.add(data.durationMs);
      }
      console.log(`STAGING_V6 ${JSON.stringify({
        input: sample.name, repeat, http: result.status, status: data.status,
        method: data.method, sourceMatches: data.top1 === session.fingerprint,
      })}`);
    }
  }
}
