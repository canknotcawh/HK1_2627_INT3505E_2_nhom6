import { expect, test } from '@playwright/test';
import { api, bearer, createBook, json, retireBook, session, type ResultPage } from './support';

const png = Buffer.from(
  'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+a/1sAAAAASUVORK5CYII=',
  'base64',
);

function samplePdf() {
  const content = 'BT /F1 18 Tf 72 720 Td (Playwright library preview) Tj ET\n';
  const objects = [
    '<< /Type /Catalog /Pages 2 0 R >>',
    '<< /Type /Pages /Kids [3 0 R] /Count 1 >>',
    '<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 5 0 R >> >> /Contents 4 0 R >>',
    '<< /Length ' + content.length + ' >>\nstream\n' + content + 'endstream',
    '<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>',
  ];
  let pdf = '%PDF-1.4\n';
  const offsets = objects.map((object, index) => {
    const offset = pdf.length;
    pdf += (index + 1) + ' 0 obj\n' + object + '\nendobj\n';
    return String(offset).padStart(10, '0') + ' 00000 n \n';
  });
  const xref = pdf.length;
  const size = objects.length + 1;
  pdf += 'xref\n0 ' + size + '\n0000000000 65535 f \n' + offsets.join('');
  pdf += 'trailer\n<< /Root 1 0 R /Size ' + size + ' >>\nstartxref\n' + xref + '\n%%EOF\n';
  return Buffer.from(pdf, 'ascii');
}

test('TC-50 | Báo cáo từ chối tệp văn bản', async ({ request }) => {
  const { user } = await session(request, 'READER');
  expect(await json(await request.post(api('/public/complaints'), {
    multipart: {
      email: user.email, fullName: user.fullName, reason: 'OTHER',
      description: 'Báo cáo thử nghiệm có tệp sai định dạng',
      image: { name: 'evidence.txt', mimeType: 'text/plain', buffer: Buffer.from('Invalid image') },
    },
  }), 400)).toMatchObject({ code: 'COMPLAINT_IMAGE_INVALID' });
});

test('TC-24, TC-37, TC-39, TC-42, TC-43, TC-55 | API PDF, đọc thử và canary', async ({ request }) => {
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const auth = bearer(admin);
  const book = await createBook(request, admin);
  const files = '/admin/books/' + book.id + '/files';
  const preview = '/public/books/' + book.id + '/preview';
  let fileId: string | undefined;
  try {
    expect(await json(await request.get(api(preview + '/source')))).toEqual({ hasPdf: false });
    const sample = samplePdf();
    const file = await json<{ id: string }>(await request.post(api(files), {
      ...auth,
      multipart: { kind: 'PREVIEW', file: { name: 'sample.pdf', mimeType: 'application/pdf', buffer: sample } },
    }), 201);
    fileId = file.id;
    const content = api(files + '/' + file.id + '/content');
    expect((await request.get(content, bearer(reader))).status()).toBe(403);
    const original = await request.get(content, auth);
    await expect(original).toBeOK();
    expect(await original.body()).toEqual(sample);
    const readingAccess = api('/users/me/books/' + book.id + '/reading-access');
    expect(await json(await request.get(readingAccess, bearer(reader)))).toMatchObject({
      hasPreviewFile: true, canPreview: true,
    });
    expect((await request.post(api(preview + '/sessions'))).status()).toBe(401);

    const reading = await json<{ token: string; pageCount: number; fingerprint: string }>(
      await request.post(api(preview + '/sessions'), bearer(reader)), 201,
    );
    expect(reading.pageCount).toBe(1);
    const page = await request.get(api(preview + '/pages/1'), { headers: { 'X-Preview-Token': reading.token } });
    await expect(page).toBeOK();
    expect(page.headers()['content-type']).toContain('image/png');
    const distributedPage = await page.body();
    expect(distributedPage.subarray(0, 8)).toEqual(png.subarray(0, 8));

    await test.step('TC-53 | Giải mã ảnh của phiên đọc vừa tạo', async () => {
      const trace = await json<{
        status: string;
        qrTokens: string[];
        session: { fingerprint: string; bookId: string; userId: string; pageNumbers: number[] };
      }>(await request.post(api('/admin/image-analyses'), {
        headers: { ...auth.headers, 'Content-Type': 'image/png' },
        data: distributedPage,
      }));
      expect(trace.status).toBe('QR_ONLY');
      expect(trace.qrTokens).toContain(reading.fingerprint);
      expect(trace.session).toMatchObject({
        fingerprint: reading.fingerprint, bookId: book.id, userId: reader.user.id, pageNumbers: [1],
      });
    });

    const link = await json<{ url: string; tokenSuffix: string }>(
      await request.post(api('/users/me/books/' + book.id + '/reading-links'), {
        ...bearer(reader), data: { purpose: 'PREVIEW' },
      }),
      201,
    );
    const pdfUrl = new URL(link.url, api('/')).href;
    const served = await request.get(pdfUrl);
    await expect(served).toBeOK();
    expect(served.headers()['content-type']).toContain('application/pdf');
    const lookup = await json<{ matched: boolean; tokens: { id: string; book: { id: string }; user: { id: string } }[] }>(
      await request.get(api('/admin/canary-tokens/matches'), { ...auth, params: { value: link.url } }),
    );
    expect(lookup.matched).toBe(true);
    expect(lookup.tokens).toEqual([expect.objectContaining({
      book: expect.objectContaining({ id: book.id }),
      user: expect.objectContaining({ id: reader.user.id }),
    })]);
    const byCode = await json<{ matched: boolean; tokens: { id: string }[] }>(
      await request.get(api('/admin/canary-tokens/matches'), {
        ...auth, params: { value: 'CNR-' + link.tokenSuffix },
      }),
    );
    expect(byCode.matched).toBe(true);
    expect(byCode.tokens).toContainEqual(expect.objectContaining({
      id: lookup.tokens[0].id, book: expect.objectContaining({ id: book.id }),
    }));
    const accesses = await json<ResultPage<{ outcome: string }>>(
      await request.get(api('/admin/canary-tokens/' + lookup.tokens[0].id + '/accesses'), auth),
    );
    expect(accesses.content).toContainEqual(expect.objectContaining({ outcome: 'OK' }));
    await expect(await request.patch(api('/admin/canary-tokens/' + lookup.tokens[0].id), { ...auth, data: { status: 'REVOKED' } })).toBeOK();
    expect((await request.get(pdfUrl)).status()).toBe(410);
  } finally {
    if (fileId) expect((await request.delete(api(files + '/' + fileId), auth)).status()).toBe(204);
    await retireBook(request, admin, book);
  }
});

test('TC-40 và TC-41 | Chỉ độc giả đang mượn được cấp bản đọc toàn văn', async ({ request }) => {
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const book = await createBook(request, admin);
  const files = api('/admin/books/' + book.id + '/files');
  const access = () => request.post(api('/users/me/books/' + book.id + '/reading-links'), {
    ...bearer(reader), data: { purpose: 'READ' },
  });
  let fileId: string | undefined;
  let loanId: string | undefined;
  try {
    const file = await json<{ id: string }>(await request.post(files, {
      ...bearer(admin),
      multipart: { kind: 'FULL', file: { name: 'full.pdf', mimeType: 'application/pdf', buffer: samplePdf() } },
    }), 201);
    fileId = file.id;
    expect(await json(await access(), 403)).toMatchObject({ code: 'LOAN_REQUIRED' });
    const loan = await json<{ id: string }>(await request.post(api('/users/me/loans'), {
      ...bearer(reader), data: { bookId: book.id },
    }), 201);
    loanId = loan.id;
    const link = await json<{ url: string }>(await access(), 201);
    const response = await request.get(new URL(link.url, api('/')).href);
    await expect(response).toBeOK();
    expect(response.headers()['content-type']).toContain('application/pdf');
    expect((await response.body()).subarray(0, 5).toString()).toBe('%PDF-');
  } finally {
    if (loanId) await expect(await request.patch(api('/admin/loans/' + loanId), { ...bearer(admin), data: { status: 'RETURNED' } })).toBeOK();
    if (fileId) expect((await request.delete(files + '/' + fileId, bearer(admin))).status()).toBe(204);
    await retireBook(request, admin, book);
  }
});

test('TC-49, TC-51, TC-52 | API gửi, xử lý và đánh dấu đã đọc báo cáo', async ({ request }) => {
  type Complaint = { id: string; code: string; status: string; adminResponse: string };
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const auth = bearer(admin);
  const { email, fullName } = reader.user;
  const path = '/public/complaints';
  const { code } = await json<{ code: string }>(await request.post(api(path), {
    multipart: {
      email, fullName, reason: 'OTHER', description: 'Báo cáo tự động bằng ảnh mẫu',
      image: { name: 'evidence.png', mimeType: 'image/png', buffer: png },
    },
  }), 201);
  const lookup = () => request.get(api(path + '/' + code), { params: { email } })
    .then(response => json<Complaint>(response));
  expect(await lookup()).toMatchObject({ code, status: 'PENDING' });
  const queue = await json<ResultPage<Complaint>>(await request.get(api('/admin/complaints'), {
    ...auth, params: { status: 'PENDING' },
  }));
  const record = queue.content.find(item => item.code === code);
  expect(record, 'Báo cáo vừa gửi phải xuất hiện trên đầu hàng đợi').toBeDefined();
  const adminPath = '/admin/complaints/' + record!.id;
  const image = await request.get(api(adminPath + '/image'), auth);
  await expect(image).toBeOK();
  expect(await image.body()).toEqual(png);

  const response = 'Đã xử lý báo cáo thử nghiệm';
  const unread = async () => (await json<{ count: number }>(
    await request.get(api('/users/me/complaints/unread-count'), bearer(reader)),
  )).count;
  const previousUnread = await unread();
  await expect(await request.patch(api(adminPath), {
    ...auth, data: { status: 'DISMISSED', adminResponse: response },
  })).toBeOK();
  expect(await lookup()).toMatchObject({ code, status: 'DISMISSED', adminResponse: response });
  const inbox = await json<Complaint[]>(await request.get(api('/users/me/complaints'), bearer(reader)));
  expect(inbox).toContainEqual(expect.objectContaining({ code, status: 'DISMISSED' }));
  expect(await unread()).toBe(previousUnread + 1);
  expect((await request.patch(api('/users/me/complaints'), { ...bearer(reader), data: { unread: false } })).status()).toBe(204);
  expect(await json(await request.get(api('/users/me/complaints/unread-count'), bearer(reader)))).toEqual({ count: 0 });
});
