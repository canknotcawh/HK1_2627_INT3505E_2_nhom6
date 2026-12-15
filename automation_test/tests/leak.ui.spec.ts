import { expect, test, type Page } from '@playwright/test';
import { adminUrl, loginForm } from './support';

const adminApi = '**/api/v1/admin';
const bookId = '00000000-0000-4000-8000-000000000001';
const tokenId = '00000000-0000-4000-8000-000000000002';
const userId = '00000000-0000-4000-8000-000000000003';
const bookTitle = 'Sách thử nghiệm truy vết';
const readerName = 'Bạn đọc thử nghiệm';
const email = 'leak-reader@example.test';
const code = 'CNR-Ab1234';
const timestamp = '2026-01-01T12:00:00Z';
const session = {
  fingerprint: 'LEAK-TEST-01', bookId, bookTitle, userId,
  canaryTokenId: tokenId, canaryCode: code, readerName,
  createdAt: timestamp, expiresAt: '2026-01-01T13:00:00Z', pageNumbers: [3],
};
const image = {
  name: 'trace-sample.png',
  mimeType: 'image/png',
  buffer: Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a/1sAAAAASUVORK5CYII=', 'base64'),
};

async function openTrace(page: Page) {
  await page.goto(adminUrl() + '/admin/login');
  await loginForm(page, 'ADMIN');
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
  await page.goto(adminUrl() + '/admin/logs');
  await expect(page.getByRole('heading', { name: 'Truy vết rò rỉ', exact: true }).last()).toBeVisible();
}

async function uploadImage(page: Page) {
  await page.getByLabel('Ảnh tra cứu', { exact: true }).setInputFiles(image);
  await expect(page.getByRole('img', { name: 'Ảnh sắp tra cứu' })).toBeVisible();
}

for (const scenario of ['qr', 'v6', 'unmatched'] as const) {
  const titles = {
    qr: 'TC-53 | Kết quả QR hiển thị đúng sách và phiên',
    v6: 'TC-54 | QR không khớp, dùng kết quả V6 vượt ngưỡng',
    unmatched: 'TC-56 | Ảnh không khớp không xác nhận phiên',
  };
  test(titles[scenario], { tag: '@admin-web' }, async ({ page }) => {
    let v6Calls = 0;
    await page.route(adminApi + '/preview-sessions/*/pages/*', route =>
      route.fulfill({ contentType: 'image/png', body: image.buffer }),
    );
    await page.route(adminApi + '/image-analyses', async route => {
      expect(route.request().method()).toBe('POST');
      expect(route.request().postDataBuffer()).toEqual(image.buffer);
      await route.fulfill({ json: {
        analysisId: 'sample-analysis', status: scenario === 'qr' ? 'QR_ONLY' : 'NOT_DETECTED',
        qrTokens: scenario === 'qr' ? [session.fingerprint] : [],
        qrRegions: [], alignment: null, session: scenario === 'qr' ? session : null,
      } });
    });
    await page.route(adminApi + '/v6-leak-checks*', async route => {
      v6Calls += 1;
      expect(route.request().postDataBuffer()).toEqual(image.buffer);
      await route.fulfill({ json: scenario === 'v6' ? {
        status: 'above_test_thresholds', elapsedMs: 300, bookId, bookTitle, pageNumber: 3,
        top1: session.fingerprint, scores: { [session.fingerprint]: 0.86 },
      } : {
        status: 'no_match', elapsedMs: 200, top1: 'unmatched', scores: { unmatched: -0.1 },
      } });
    });
    await page.route(adminApi + '/preview-sessions/' + session.fingerprint, async route => {
      expect(new URL(route.request().url()).pathname.split('/').at(-1)).toBe(session.fingerprint);
      await route.fulfill({ json: session });
    });
    await openTrace(page);
    await uploadImage(page);
    await page.getByRole('button', { name: 'Tra cứu ảnh này' }).click();
    const result = page.getByRole('region', { name: 'Kết quả truy vết' });
    if (scenario === 'unmatched') {
      await expect(result.getByRole('status')).toContainText('Không xác định được ảnh này.');
      await expect(result.getByRole('heading', { name: 'Thông tin phiên đọc' })).toHaveCount(0);
      await expect(result.getByRole('link', { name: 'Mở trang xếp hạng' })).toHaveCount(0);
    } else {
      await expect(result.getByText(bookTitle, { exact: true }).first()).toBeVisible();
      await expect(result.getByText(session.fingerprint, { exact: true })).toBeVisible();
      await expect(result.getByText(scenario === 'qr' ? '100%' : 'Fingerprint V6 vượt ngưỡng', { exact: true })).toBeVisible();
    }
    expect(v6Calls).toBe(scenario === 'qr' ? 0 : 1);
  });
}

test('TC-65 | Hiển thị phần đọc watermark theo cấu hình', { tag: '@admin-web' }, async ({ page }) => {
  const watermark = page.getByRole('region', { name: 'Đọc chữ watermark trên ảnh' });
  if (process.env.VITE_SHOW_WATERMARK_READER !== 'true') {
    await openTrace(page);
    await uploadImage(page);
    await expect(watermark).toHaveCount(0);
    await expect(page.getByRole('button', { name: 'Đọc watermark' })).toHaveCount(0);
    return;
  }
  await page.route(adminApi + '/watermark-readings', async route => {
    expect(route.request().method()).toBe('POST');
    expect(route.request().postDataBuffer()).toEqual(image.buffer);
    await route.fulfill({ json: {
      read: { emails: [email], cnrCodes: ['Ab1234'], datetimes: [] },
      candidates: [{
        tokenId, code, email, fullName: readerName, bookId, bookTitle, issuedAt: timestamp,
        emailMatch: true, codeMatch: 'FULL',
      }],
    } });
  });
  await openTrace(page);
  await uploadImage(page);
  await watermark.getByRole('button', { name: 'Đọc watermark', exact: true }).click();
  await expect(watermark.getByText(email, { exact: true })).toBeVisible();
  await expect(watermark.getByText(code, { exact: true })).toBeVisible();
  await expect(watermark.getByText('Khớp đủ mã', { exact: true })).toBeVisible();
  await watermark.getByRole('link', { name: 'Xếp hạng nghi vấn', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\/logs\/ranking\?/);
  const params = new URL(page.url()).searchParams;
  expect(params.get('bookId')).toBe(bookId);
  expect(params.get('tokenId')).toBe(tokenId);
});

for (const withSignals of [true, false]) {
  test(withSignals ? 'TC-55, TC-57 và TC-59 | Tra CNR, xếp hạng có bằng chứng và xem lại lịch sử'
    : 'TC-58 | Xếp hạng khi không nhập trang và thời điểm', { tag: '@admin-web' }, async ({ page }) => {
    const investigationId = 'saved-analysis';
    const summary = 'Nhận định AI từ dữ liệu phiên mẫu';
    let saved = false;
    let analyses = 0;
    const pageEvidence = 'Đã xem đúng trang 3';
    const timeEvidence = 'Đọc gần thời điểm chụp';
    const capture = '2026-01-01T12:05';
    const result = {
      window: { book_id: bookId, from: timestamp, to: '2026-01-01T13:00:00Z' },
      total_candidates_evaluated: 1, model: 'fixture-ai', summary,
      ranked_suspects: [{
        rank: 1, direct_match: true, user_id: userId, email, full_name: readerName, user_status: 'ACTIVE',
        deterministic_score: 75, raw_score: 12, max_session_score: 12, suspicious_session_count: 1,
        score_risk_level: 'HIGH', risk_level: 'HIGH', confidence: 0.9, ai_above_score: false,
        breakdown: {}, context_points: {}, raw_counts: {}, capped_counts: {}, detected_combinations: [],
        reasoning: 'Cần kiểm tra phiên mẫu.',
        evidence: [
          { kind: 'canary-match', label: 'Khớp canary', points: 8, count: 1, strength: 'very_strong' },
          ...(withSignals ? [
            { kind: 'viewed-page', label: pageEvidence, points: 2, count: 1, strength: 'strong' },
            { kind: 'near-capture-time', label: timeEvidence, points: 2, count: 1, strength: 'medium' },
          ] : []),
        ],
      }],
    };
    const investigation = {
      id: investigationId, createdAt: timestamp, bookId, bookTitle, directMatchTokenId: tokenId,
      windowFrom: result.window.from, windowTo: result.window.to, model: result.model,
      candidateCount: 1, suspectCount: 1, topSuspectEmail: email, summary,
    };
    await page.route('**/api/v1/admin/canary-tokens/matches?**', async route => {
      expect(new URL(route.request().url()).searchParams.get('value')).toBe(code);
      await route.fulfill({ json: { tokens: [{
        id: tokenId, tokenPrefix: 'cnr_Ab1234', purpose: 'READ', issuedAt: timestamp,
        book: { id: bookId, title: bookTitle }, user: { id: userId, email, fullName: readerName },
      }] } });
    });
    await page.route(adminApi + '/leak-investigations', async route => {
      analyses += 1;
      const body = route.request().postDataJSON();
      expect(body).toMatchObject({ book_id: bookId, direct_match_token_id: tokenId });
      if (withSignals) {
        expect(body.page_number).toBe(3);
        expect(body.captured_at).toBe(await page.evaluate(value => new Date(value).toISOString(), capture));
      } else {
        expect(body).not.toHaveProperty('page_number');
        expect(body).not.toHaveProperty('captured_at');
      }
      saved = true;
      await route.fulfill({ json: result });
    });
    await page.route(url => url.pathname === '/api/v1/admin/leak-investigations', route => {
      if (route.request().method() !== 'GET') return route.fallback();
      return route.fulfill({ json: {
        content: saved ? [investigation] : [],
        page: { number: 0, size: 20, totalPages: saved ? 1 : 0, totalElements: saved ? 1 : 0 },
      } });
    });
    await page.route(adminApi + '/leak-investigations/' + investigationId, route =>
      route.fulfill({ json: { ...investigation, result } }),
    );

    await openTrace(page);
    const lookup = page.getByRole('region', { name: 'Tra mã CNR trên ảnh' });
    await lookup.getByRole('textbox', { name: 'Mã CNR trên ảnh', exact: true }).fill(code);
    await lookup.getByRole('button', { name: 'Tra mã', exact: true }).click();
    await expect(lookup.getByText(bookTitle, { exact: false })).toBeVisible();
    await lookup.getByRole('button', { name: 'Xếp hạng nghi vấn', exact: true }).click();
    await lookup.getByRole('link', { name: 'Mở trang xếp hạng' }).click();
    if (withSignals) {
      await page.getByLabel('Trang trong ảnh', { exact: true }).fill('3');
      await page.getByLabel('Thời điểm chụp ảnh', { exact: true }).fill(capture);
    }
    await page.getByRole('button', { name: 'Xếp hạng nghi vấn', exact: true }).click();
    await expect(page.getByRole('region', { name: 'Nhận định tổng hợp' })).toContainText(summary);
    await expect(page.getByRole('button', { name: new RegExp(readerName) })).toHaveAttribute('aria-expanded', 'true');
    const evidence = page.getByRole('region', { name: 'Bằng chứng của hệ thống' });
    const pageItem = evidence.getByRole('listitem').filter({ hasText: pageEvidence });
    const timeItem = evidence.getByRole('listitem').filter({ hasText: timeEvidence });
    if (withSignals) {
      await expect(pageItem).toBeVisible();
      await expect(timeItem).toBeVisible();
    } else {
      await expect(pageItem).toHaveCount(0);
      await expect(timeItem).toHaveCount(0);
    }
    if (withSignals) {
      await page.getByRole('link', { name: 'Quay lại truy vết' }).click();
      const row = page.getByRole('row').filter({ hasText: bookTitle });
      await row.getByRole('link', { name: 'Xem kết quả' }).click();
      await expect(page).toHaveURL(/investigation=saved-analysis$/);
      await expect(page.getByRole('region', { name: 'Nhận định tổng hợp' })).toContainText(summary);
    }
    expect(analyses).toBe(1);
  });
}
