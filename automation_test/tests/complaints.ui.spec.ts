import { expect, test, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { adminUrl, loginForm, readerUrl } from './support';

const evidencePng = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a/1sAAAAASUVORK5CYII=',
  'base64',
);
const evidenceFile = { name: 'evidence.png', mimeType: 'image/png', buffer: evidencePng };

async function fillReport(page: Page) {
  const email = randomUUID() + '@example.test';
  await page.goto(readerUrl() + '/complaint');
  const form = page.getByRole('region', { name: 'Gửi báo cáo mới' });
  await form.getByLabel('Họ và tên', { exact: true }).fill('Playwright Reader');
  await form.getByLabel('Email nhận phản hồi', { exact: true }).fill(email);
  await form.getByRole('combobox').selectOption('OTHER');
  return { email, form };
}

test('TC-49 | Gửi báo cáo có ảnh và tra cứu theo mã', { tag: '@main-web' }, async ({ page }) => {
  const { email, form } = await fillReport(page);
  await form.locator('input[type=file]').setInputFiles(evidenceFile);
  await expect(form.getByRole('img', { name: 'Ảnh bằng chứng đã chọn' })).toBeVisible();
  await form.getByRole('button', { name: 'Gửi báo cáo' }).click();
  await expect(page.getByRole('status').filter({ hasText: 'Đã gửi báo cáo' })).toBeVisible();
  const lookup = page.getByRole('region', { name: 'Tra cứu kết quả' });
  await expect(lookup.getByLabel('Mã báo cáo')).toHaveValue(/^KN-/);
  await lookup.getByLabel('Email', { exact: true }).fill(email);
  await lookup.getByRole('button', { name: 'Tra cứu', exact: true }).click();
  await expect(lookup.getByRole('status')).toContainText('Đang chờ quản trị viên xem xét');
});

test('TC-66 | Từ khiếu nại có ảnh đến truy vết, phân tích AI và phản hồi', { tag: '@admin-web' }, async ({ page, context }) => {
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

  await admin.route('**/api/v1/admin/book-preview-logs/analyze-image', route =>
    route.fulfill({ json: {
      analysisId: randomUUID(), status: 'QR_ONLY', qrTokens: [fingerprint], qrRegions: [], alignment: null,
      session: { bookId, bookTitle, userId, readerName, canaryTokenId: tokenId, fingerprint, createdAt, expiresAt },
    } }),
  );
  await admin.route('**/api/v1/admin/leak-predictions/analyze', async route => {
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
      admin.waitForRequest(request => new URL(request.url()).pathname.endsWith('/book-preview-logs/analyze-image')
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
      admin.waitForRequest(request => new URL(request.url()).pathname.endsWith('/leak-predictions/analyze')
        && request.method() === 'POST'),
      admin.getByRole('button', { name: 'Xếp hạng nghi vấn', exact: true }).click(),
    ]);
    expect(analysis.postDataJSON()).toMatchObject({ book_id: bookId, direct_match_token_id: tokenId });
    await expect(admin.getByRole('region', { name: 'Nhận định tổng hợp' })).toContainText(complaintSummary);
    await expect(admin.getByRole('button', { name: new RegExp(readerName) })).toBeVisible();
  });

  await test.step('Admin phản hồi đúng khiếu nại và người gửi tra cứu kết quả', async () => {
    await admin.goto(adminUrl() + '/admin/complaints');
    await complaintButton.click();
    await complaint.getByLabel('Phản hồi gửi độc giả').fill(complaintSummary);
    await complaint.getByRole('button', { name: 'Xác nhận có rò rỉ' }).click();
    await expect(complaintButton).toContainText('Đã xác nhận');
    await lookup.getByLabel('Email', { exact: true }).fill(email);
    await lookup.getByRole('button', { name: 'Tra cứu', exact: true }).click();
    const outcome = lookup.getByRole('status');
    await expect(outcome).toContainText('Đã xác nhận và đang xử lý');
    await expect(outcome).toContainText(complaintSummary);
  });
});

test('TC-50 | Tệp văn bản bị từ chối khi gửi báo cáo', { tag: '@main-web' }, async ({ page }) => {
  const { form } = await fillReport(page);
  await form.locator('input[type=file]').setInputFiles({
    name: 'evidence.txt', mimeType: 'text/plain', buffer: Buffer.from('Không phải ảnh'),
  });
  await expect(form.getByRole('alert')).toHaveText('Chỉ nhận ảnh PNG, JPG hoặc WebP.');
  await form.getByRole('button', { name: 'Gửi báo cáo' }).click();
  await expect(form.getByRole('alert')).toHaveText('Hãy đính kèm ảnh bằng chứng.');
  await expect(page.getByRole('status').filter({ hasText: 'Đã gửi báo cáo' })).toHaveCount(0);
});
