import { expect, test, type Locator, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { adminUrl, api, json, loginForm, readerUrl } from './support';

const bookId = process.env.E2E_AI_COMPLAINT_BOOK_ID;
const apiTimeout = 120_000;

function watchPost(page: Page, path: string, timeout = apiTimeout) {
  const endpoint = new URL(api(path));
  return page.waitForResponse(response => {
    const actual = new URL(response.url());
    return response.request().method() === 'POST'
      && actual.origin === endpoint.origin && actual.pathname === endpoint.pathname;
  }, { timeout });
}

async function readyPage(page: Page, number: number) {
  const image = page.getByRole('dialog').getByRole('img', {
    name: `Trang ${number} của bản đọc thử`, exact: true,
  });
  await expect(image).toBeVisible({ timeout: apiTimeout });
  await expect.poll(() => image.evaluate(element =>
    element instanceof HTMLImageElement && element.complete && element.naturalWidth > 0,
  )).toBe(true);
  await image.scrollIntoViewIfNeeded();
  return image;
}

async function croppedScreenshot(page: Page, image: Locator, rightSide: boolean) {
  const clip = await image.evaluate((element, right) => {
    const bounds = element.getBoundingClientRect();
    const viewport = element.closest('.book-preview-dialog__pdf-scroll')!.getBoundingClientRect();
    const left = Math.max(bounds.left, viewport.left, 0);
    const top = Math.max(bounds.top, viewport.top, 0);
    const width = Math.min(bounds.right, viewport.right, innerWidth) - left;
    const height = Math.min(bounds.bottom, viewport.bottom, innerHeight) - top;
    return right
      ? { x: left + width * 0.25, y: top + height * 0.18, width: width * 0.73, height: height * 0.8 }
      : { x: left + width * 0.02, y: top + height * 0.02, width: width * 0.73, height: height * 0.8 };
  }, rightSide);
  return page.screenshot({ type: 'jpeg', quality: 95, clip });
}

test('AI thật | Truy vết 5 ảnh từ một phiên đọc thử PDF', { tag: '@live-ai' }, async ({ browser, page }, testInfo) => {
  test.skip(!bookId, 'Set E2E_AI_COMPLAINT_BOOK_ID to a test book with a two-page PDF preview');
  test.setTimeout(12 * 60_000);

  await page.goto(readerUrl() + '/login');
  const [authentication] = await Promise.all([
    watchPost(page, '/public/auth/login'),
    loginForm(page, 'READER'),
  ]);
  const { user: reader } = await json<{ user: { id: string; email: string } }>(authentication);
  await expect(page).toHaveURL(/\/dashboard$/);
  await page.goto(readerUrl() + '/books/' + bookId);
  const [created] = await Promise.all([
    watchPost(page, '/public/books/' + bookId + '/preview/sessions'),
    page.getByRole('button', { name: 'Đọc thử', exact: true }).click(),
  ]);
  const reading = await json<{ fingerprint: string; pageCount: number }>(created, 201);
  expect(reading.fingerprint).toMatch(/^[\da-f]{12}$/i);
  expect(reading.pageCount).toBeGreaterThanOrEqual(2);

  const images = await test.step('Chụp hai ảnh toàn màn hình và ba ảnh cắt từ cùng một phiên', async () => {
    const first = await readyPage(page, 1);
    const evidence = [
      { name: 'page-1-screen.jpg', buffer: await page.screenshot({ type: 'jpeg', quality: 95 }) },
      { name: 'page-1-crop-left.jpg', buffer: await croppedScreenshot(page, first, false) },
      { name: 'page-1-crop-right.jpg', buffer: await croppedScreenshot(page, first, true) },
    ];
    await page.getByRole('dialog').locator('.book-preview-dialog__pdf-scroll').evaluate(viewport => {
      viewport.scrollTop = viewport.scrollHeight;
    });
    const second = await readyPage(page, 2);
    evidence.push(
      { name: 'page-2-screen.jpg', buffer: await page.screenshot({ type: 'jpeg', quality: 95 }) },
      { name: 'page-2-crop.jpg', buffer: await croppedScreenshot(page, second, false) },
    );
    return evidence;
  });
  await page.getByRole('button', { name: 'Đóng preview' }).click();

  const reporter = await browser.newPage();
  const admin = await browser.newPage();
  const results: Array<{
    file: string; code: string; fingerprintFound: boolean; ocrHttp: number;
    textFound: boolean; readerEmailMatched: boolean;
  }> = [];
  let rankingResult: { http: number; withCanary: boolean; model?: string; candidates?: number } | undefined;
  try {
    const reports = await test.step('Gửi 5 báo cáo qua cổng bạn đọc', async () => {
      const submitted = [];
      for (const image of images) {
        await reporter.goto(readerUrl() + '/complaint');
        const form = reporter.locator('form');
        await form.getByLabel('Họ và tên', { exact: true }).fill('Playwright Live AI');
        await form.getByLabel('Email', { exact: true }).fill(randomUUID() + '@example.test');
        await form.getByRole('radio', { name: /Lý do khác/ }).check();
        await form.getByLabel('Mô tả lý do của bạn').fill('Kiểm thử AI staging: ' + image.name);
        await form.locator('input[type=file]').setInputFiles({ ...image, mimeType: 'image/jpeg' });
        const [response] = await Promise.all([
          watchPost(reporter, '/public/complaints'),
          form.getByRole('button', { name: 'Gửi báo cáo' }).click(),
        ]);
        const { code } = await json<{ code: string }>(response, 201);
        expect(code).toMatch(/^KN-/);
        await expect(reporter.getByRole('heading', { name: 'Đã nhận báo cáo của bạn' })).toBeVisible();
        submitted.push({ ...image, code });
      }
      expect(new Set(submitted.map(report => report.code)).size).toBe(5);
      return submitted;
    });

    await admin.goto(adminUrl() + '/admin/login');
    await loginForm(admin, 'ADMIN');
    await expect(admin).toHaveURL(/\/admin\/dashboard$/);
    let rankingHref: string | null = null;
    for (const report of reports) {
      await test.step(`Truy vết và đọc watermark ${report.code} (${report.name})`, async () => {
        await admin.goto(adminUrl() + '/admin/complaints');
        const button = admin.getByRole('button', { name: new RegExp(report.code) });
        await button.click();
        const complaint = admin.getByRole('listitem').filter({ has: button });
        const link = complaint.getByRole('link', { name: 'Truy vết ảnh này' });
        const complaintId = new URL((await link.getAttribute('href'))!, adminUrl()).searchParams.get('complaintId');
        expect(complaintId).toMatch(/^[\da-f-]{36}$/i);
        const [download] = await Promise.all([
          admin.waitForResponse(response => response.url() === api('/admin/complaints/' + complaintId + '/image')),
          link.click(),
        ]);
        expect(await download.body()).toEqual(report.buffer);
        await expect(admin.getByRole('img', { name: 'Ảnh sắp tra cứu' })).toBeVisible();
        const [analysis] = await Promise.all([
          watchPost(admin, '/admin/image-analyses'),
          admin.getByRole('button', { name: 'Tra cứu ảnh này' }).click(),
        ]);
        expect.soft(analysis.ok(), `Tra cứu ảnh ${report.code}`).toBe(true);
        const trace = admin.getByRole('region', { name: 'Kết quả truy vết' });
        await expect(trace.or(admin.getByText(/Tra cứu thất bại/)).first()).toBeVisible({ timeout: apiTimeout });
        const fingerprint = trace.getByText(reading.fingerprint, { exact: true }).first();
        await expect.soft(fingerprint, `Mã phiên của ${report.code}`).toBeVisible({ timeout: 10_000 });
        const fingerprintFound = await fingerprint.isVisible();
        if (fingerprintFound && !rankingHref) {
          const rankingLink = trace.getByRole('link', { name: 'Mở trang xếp hạng' });
          if (await rankingLink.count()) rankingHref = await rankingLink.first().getAttribute('href');
        }

        const [ocr] = await Promise.all([
          watchPost(admin, '/admin/watermark-readings'),
          admin.getByRole('button', { name: 'Đọc watermark', exact: true }).click(),
        ]);
        expect.soft(ocr.ok(), `OCR watermark ${report.code}`).toBe(true);
        const ocrResult = ocr.ok() ? (await ocr.json()).read : null;
        if (ocrResult) {
          expect(ocrResult).toEqual({
            emails: expect.any(Array), cnrCodes: expect.any(Array), datetimes: expect.any(Array),
          });
        }
        results.push({
          file: report.name, code: report.code, fingerprintFound, ocrHttp: ocr.status(),
          textFound: !!(ocrResult?.emails.length || ocrResult?.cnrCodes.length),
          readerEmailMatched: ocrResult?.emails.includes(reader.email) ?? false,
        });
      });
    }

    await test.step('Xếp hạng AI cho sách của phiên tìm được', async () => {
      expect(rankingHref, 'Cần kết quả truy vết có liên kết xếp hạng').toBeTruthy();
      await admin.goto(new URL(rankingHref!, adminUrl()).href);
      const tokenId = new URL(admin.url()).searchParams.get('tokenId');
      if (tokenId) expect(tokenId).toMatch(/^[\da-f-]{36}$/i);
      const [response] = await Promise.all([
        watchPost(admin, '/admin/leak-investigations'),
        admin.getByRole('button', { name: 'Xếp hạng nghi vấn', exact: true }).click(),
      ]);
      rankingResult = { http: response.status(), withCanary: tokenId !== null };
      const payload = response.request().postDataJSON();
      expect(payload).toMatchObject({ book_id: bookId });
      if (tokenId) expect(payload).toMatchObject({ direct_match_token_id: tokenId });
      else expect(payload).not.toHaveProperty('direct_match_token_id');
      expect(response.ok()).toBe(true);
      const ranking = await response.json();
      rankingResult = { ...rankingResult, model: ranking.model, candidates: ranking.ranked_suspects?.length };
      expect(ranking.model).toBeTruthy();
      expect(ranking.ranked_suspects).toEqual(expect.arrayContaining([
        expect.objectContaining(tokenId ? { user_id: reader.id, direct_match: true } : { user_id: reader.id }),
      ]));
      await expect(admin.getByRole('region', { name: 'Nhận định tổng hợp' })).toBeVisible();
    });
  } finally {
    await testInfo.attach('live-ai-results', {
      body: JSON.stringify({ fingerprint: reading.fingerprint, images: results, ranking: rankingResult }, null, 2),
      contentType: 'application/json',
    });
    await Promise.all([reporter.close(), admin.close()]);
  }
});
