import { expect, test, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { adminUrl, api, bearer, json, loginForm, readerUrl, session } from './support';

const evidencePng = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a/1sAAAAASUVORK5CYII=',
  'base64',
);
const evidenceFile = { name: 'evidence.png', mimeType: 'image/png', buffer: evidencePng };

async function fillReport(page: Page) {
  const email = randomUUID() + '@example.test';
  await page.goto(readerUrl() + '/complaint');
  const form = page.locator('form');
  await form.getByLabel('Họ và tên', { exact: true }).fill('Playwright Reader');
  await form.getByLabel('Email', { exact: true }).fill(email);
  await form.getByRole('radio', { name: /Lý do khác/ }).check();
  await form.getByLabel('Mô tả lý do của bạn').fill('Báo cáo thử nghiệm Playwright');
  return { email, form };
}

test('TC-49 | Gửi báo cáo có ảnh và tra cứu theo mã', { tag: '@main-web' }, async ({ page }) => {
  const { email, form } = await fillReport(page);
  await form.locator('input[type=file]').setInputFiles(evidenceFile);
  await expect(form.getByRole('img', { name: 'Ảnh bằng chứng đã chọn' })).toBeVisible();
  await form.getByRole('button', { name: 'Gửi báo cáo' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Đã nhận báo cáo của bạn' })).toBeVisible();
  await page.getByRole('button', { name: 'Tra cứu kết quả', exact: true }).click();
  const lookup = page.getByRole('region', { name: 'Tra cứu kết quả' });
  await expect(lookup.getByLabel('Mã báo cáo')).toHaveValue(/^KN-/);
  await lookup.getByLabel('Email', { exact: true }).fill(email);
  await lookup.getByRole('button', { name: 'Tra cứu', exact: true }).click();
  await expect(lookup.getByRole('status')).toContainText('Đang chờ quản trị viên xem xét');
});

test('admin-web 31, 46 | Từ khiếu nại có ảnh đến truy vết, phân tích AI và phản hồi', { tag: '@admin-web' }, async ({ page, context }) => {
  const bookId = randomUUID();
  const tokenId = randomUUID();
  const userId = randomUUID();
  const complaintSummary = 'Đã kiểm tra phiên đọc và bằng chứng liên quan.';
  const bookTitle = 'Sách mẫu từ ảnh khiếu nại';
  const readerName = 'Bạn đọc trong phiên mẫu';
  const fingerprint = 'complaint-trace-01';
  const createdAt = '2026-01-01T12:00:00Z';
  const expiresAt = '2026-01-01T13:00:00Z';

  const { email, form } = await fillReport(page);
  await form.locator('input[type=file]').setInputFiles(evidenceFile);
  await form.getByRole('button', { name: 'Gửi báo cáo' }).click();
  await page.getByRole('button', { name: 'Tra cứu kết quả', exact: true }).click();
  const lookup = page.getByRole('region', { name: 'Tra cứu kết quả' });
  const codeField = lookup.getByLabel('Mã báo cáo');
  await expect(codeField).toHaveValue(/^KN-/);
  const code = await codeField.inputValue();

  const admin = await context.newPage();
  await admin.goto(adminUrl() + '/admin/login');
  await loginForm(admin, 'ADMIN');
  await expect(admin).toHaveURL(/\/admin\/dashboard$/);
  await admin.goto(adminUrl() + '/admin/complaints');
  const complaintButton = admin.getByRole('button', { name: new RegExp(code) });
  await complaintButton.click();
  const complaint = admin.getByRole('listitem').filter({ has: complaintButton });
  await expect(complaint.getByRole('img', { name: 'Ảnh bằng chứng của độc giả' })).toBeVisible();
  await expect(complaint.getByText(email, { exact: false })).toBeVisible();
  const traceLink = complaint.getByRole('link', { name: 'Truy vết ảnh này' });
  const traceUrl = new URL((await traceLink.getAttribute('href'))!, adminUrl());
  const complaintId = traceUrl.searchParams.get('complaintId');
  expect(complaintId).toMatch(/^[\da-f-]{36}$/i);

  await admin.route('**/api/v1/admin/image-analyses', route =>
    route.fulfill({ json: {
      analysisId: randomUUID(), status: 'QR_ONLY', qrTokens: [fingerprint], qrRegions: [], alignment: null,
      session: { bookId, bookTitle, userId, readerName, canaryTokenId: tokenId, fingerprint, createdAt, expiresAt },
    } }),
  );
  await admin.route('**/api/v1/admin/leak-investigations', async route => {
    await route.fulfill({ json: {
      window: { from: createdAt, to: expiresAt, book_id: bookId },
      total_candidates_evaluated: 1, model: 'fixture-ai', summary: complaintSummary,
      ranked_suspects: [{
        rank: 1, direct_match: true, user_id: userId, email: 'suspect@example.test', full_name: readerName,
        user_status: 'ACTIVE', deterministic_score: 75, raw_score: 12, max_session_score: 12,
        suspicious_session_count: 1, score_risk_level: 'HIGH', risk_level: 'HIGH', confidence: 0.9,
        ai_above_score: false, breakdown: {}, context_points: {}, raw_counts: {}, capped_counts: {},
        detected_combinations: [], reasoning: 'Mã canary trỏ đến phiên đọc mẫu.',
      }],
    } });
  });

  await test.step('Mở trang truy vết và phân tích chính ảnh đã gửi', async () => {
    const [downloaded] = await Promise.all([
      admin.waitForResponse(response =>
        new URL(response.url()).pathname === '/api/v1/admin/complaints/' + complaintId + '/image'
        && response.request().method() === 'GET',
      ),
      traceLink.click(),
    ]);
    expect(downloaded.ok()).toBe(true);
    expect(await downloaded.body()).toEqual(evidencePng);
    await expect(admin.getByRole('img', { name: 'Ảnh sắp tra cứu' })).toBeVisible();

    const [sent] = await Promise.all([
      admin.waitForRequest(request => new URL(request.url()).pathname.endsWith('/image-analyses')
        && request.method() === 'POST'),
      admin.getByRole('button', { name: 'Tra cứu ảnh này' }).click(),
    ]);
    expect(sent.postDataBuffer()).toEqual(evidencePng);
    const trace = admin.getByRole('region', { name: 'Kết quả truy vết' });
    await expect(trace.getByText(fingerprint, { exact: true })).toBeVisible();
    await trace.getByRole('link', { name: 'Mở trang xếp hạng' }).click();
    await expect(admin).toHaveURL(/\/admin\/logs\/ranking\?/);
  });

  await test.step('Xếp hạng AI với sách và canary của phiên vừa truy vết', async () => {
    const [analysis] = await Promise.all([
      admin.waitForRequest(request => new URL(request.url()).pathname.endsWith('/leak-investigations')
        && request.method() === 'POST'),
      admin.getByRole('button', { name: 'Xếp hạng nghi vấn', exact: true }).click(),
    ]);
    expect(analysis.postDataJSON()).toMatchObject({ book_id: bookId, direct_match_token_id: tokenId });
    await expect(admin.getByRole('region', { name: 'Nhận định tổng hợp' })).toContainText(complaintSummary);
    await expect(admin.getByRole('button', { name: new RegExp(readerName) })).toBeVisible();
  });

  await test.step('admin-web 46 | Admin phản hồi, người gửi tra cứu kết quả', async () => {
    await admin.goto(adminUrl() + '/admin/complaints');
    await complaintButton.click();
    await complaint.getByLabel('Phản hồi gửi độc giả').fill(complaintSummary);
    await complaint.getByRole('button', { name: 'Xác nhận có rò rỉ' }).click();
    await expect(complaintButton).toContainText('Đã xác nhận');
    await admin.reload();
    await admin.getByRole('tab', { name: 'Đã xác nhận', exact: true }).click();
    await expect(complaintButton).toContainText('Đã xác nhận');
    await complaintButton.click();
    await expect(complaint.getByText(complaintSummary, { exact: true })).toBeVisible();
    await page.goto(readerUrl() + '/complaint');
    await page.getByRole('tab', { name: 'Tra cứu kết quả' }).click();
    await codeField.fill(code);
    await lookup.getByLabel('Email', { exact: true }).fill(email);
    await lookup.getByRole('button', { name: 'Tra cứu', exact: true }).click();
    const outcome = lookup.getByRole('status');
    await expect(outcome).toContainText('Đã xác nhận và đang xử lý');
    await expect(outcome).toContainText(complaintSummary);
  });
});

test.describe('Khiếu nại admin-web', () => {
  const statuses = [
    ['PENDING', 'Chờ xử lý'],
    ['CONFIRMED', 'Đã xác nhận'],
    ['DISMISSED', 'Không đủ cơ sở'],
  ] as const;
  const codes = new Map<string, string>();
  const note = 'Bằng chứng thử nghiệm ' + randomUUID();

  test.beforeAll(async ({ request }) => {
    const auth = bearer(await session(request, 'ADMIN'));
    for (const [status] of statuses) {
      const { code } = await json<{ code: string }>(await request.post(api('/public/complaints'), {
        multipart: {
          fullName: 'Playwright Reporter', email: randomUUID() + '@example.test',
          reason: 'OTHER', description: note, image: evidenceFile,
        },
      }), 201);
      codes.set(status, code);
      if (status !== 'PENDING') {
        const reports = await json<{ content: { id: string; code: string }[] }>(
          await request.get(api('/admin/complaints'), { ...auth, params: { status: 'PENDING' } }),
        );
        const report = reports.content.find(item => item.code === code);
        expect(report).toBeDefined();
        await expect(await request.patch(api('/admin/complaints/' + report!.id), {
          ...auth, data: { status, adminResponse: 'Đã xem báo cáo thử nghiệm.' },
        })).toBeOK();
      }
    }
  });

  test.beforeEach(async ({ page }) => {
    await page.goto(adminUrl() + '/admin/login');
    await loginForm(page, 'ADMIN');
    await expect(page).toHaveURL(/\/admin\/dashboard$/);
    await page.goto(adminUrl() + '/admin/complaints');
  });

  test('admin-web 45 | Xem chi tiết khiếu nại mới', { tag: '@admin-web' }, async ({ page }) => {
    const { email, form } = await fillReport(page);
    const reportNote = 'Ghi chú từ main-web ' + randomUUID();
    await form.getByLabel('Mô tả lý do của bạn').fill(reportNote);
    await form.locator('input[type=file]').setInputFiles(evidenceFile);
    await form.getByRole('button', { name: 'Gửi báo cáo' }).click();
    await page.getByRole('button', { name: 'Tra cứu kết quả', exact: true }).click();
    const codeField = page.getByRole('region', { name: 'Tra cứu kết quả' }).getByLabel('Mã báo cáo');
    await expect(codeField).toHaveValue(/^KN-/);
    const code = await codeField.inputValue();

    await page.goto(adminUrl() + '/admin/complaints');
    await page.getByRole('tab', { name: 'Chờ xử lý', exact: true }).click();
    const button = page.getByRole('button', { name: new RegExp(code) });
    await expect(button).toContainText('Chờ xử lý');
    await button.click();
    const report = page.getByRole('listitem').filter({ has: button });
    await expect(report).toContainText('Playwright Reader');
    await expect(report).toContainText(email);
    await expect(report).toContainText('Lý do khác');
    await expect(report).toContainText(reportNote);
    await expect(report.getByRole('img')).toBeVisible();
  });

  for (const [index, [status, label]] of statuses.entries()) {
    test(`admin-web ${47 + index} | Lọc ${label}`, { tag: '@admin-web' }, async ({ page }) => {
      await page.getByRole('tab', { name: 'Tất cả', exact: true }).click();
      await expect(page.getByRole('tab', { name: 'Tất cả', exact: true })).toHaveAttribute('aria-selected', 'true');
      const tab = page.getByRole('tab', { name: label, exact: true });
      await tab.click();
      await expect(tab).toHaveAttribute('aria-selected', 'true');
      const cards = page.getByRole('main').getByRole('listitem');
      await expect(cards.filter({ hasText: codes.get(status)! })).toBeVisible();
      await expect(cards.filter({ hasNotText: label })).toHaveCount(0);
      for (const [otherStatus, code] of codes) {
        if (otherStatus !== status) await expect(cards.filter({ hasText: code })).toHaveCount(0);
      }
      await tab.click();
      await expect(cards.filter({ hasText: codes.get(status)! })).toBeVisible();
    });
  }
});

test('TC-50 | Tệp văn bản bị từ chối khi gửi báo cáo', { tag: '@main-web' }, async ({ page }) => {
  const { form } = await fillReport(page);
  await form.locator('input[type=file]').setInputFiles({
    name: 'evidence.txt', mimeType: 'text/plain', buffer: Buffer.from('Không phải ảnh'),
  });
  await expect(form.getByRole('alert')).toHaveText('Chỉ nhận ảnh PNG, JPG hoặc WebP.');
  await form.getByRole('button', { name: 'Gửi báo cáo' }).click();
  await expect(form.getByRole('alert')).toHaveText('Hãy đính kèm ảnh bằng chứng.');
  await expect(page.getByRole('status').filter({ hasText: 'Đã nhận báo cáo của bạn' })).toHaveCount(0);
});
