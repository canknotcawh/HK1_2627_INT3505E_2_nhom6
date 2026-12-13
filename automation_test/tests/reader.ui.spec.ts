import { expect, test, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { api, bearer, createBook, credentials, loginForm, newTitle, readerUrl, retireBook, session } from './support';

async function openLogin(page: Page) {
  await page.goto(readerUrl());
  await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
}

for (const duplicate of [true, false]) {
  test(duplicate ? 'TC-02 | Đăng ký trùng email' : 'TC-03 | Mật khẩu đăng ký không đạt chính sách', { tag: '@main-web' }, async ({ page, request }) => {
    await openLogin(page);
    await page.getByRole('button', { name: 'Chưa có tài khoản? Đăng ký' }).click();
    await page.getByPlaceholder('Họ và tên', { exact: true }).fill(newTitle());
    await page.getByPlaceholder('Email', { exact: true }).fill(
      duplicate ? credentials('READER').email : randomUUID() + '@example.test',
    );
    const password = page.getByPlaceholder('Mật khẩu', { exact: true });
    await password.fill(duplicate ? 'Lms!Aa9-' + randomUUID() : 'short');
    await page.getByRole('button', { name: 'Đăng ký', exact: true }).click();
    if (duplicate) {
      await expect(page.getByRole('alert')).toHaveText('Email đã được đăng ký, hãy đăng nhập.');
      await session(request, 'READER');
    } else {
      expect(await password.evaluate(input => (input as HTMLInputElement).validity.tooShort)).toBe(true);
    }
    await expect(page.getByRole('button', { name: 'Đăng ký', exact: true })).toBeVisible();
  });
}

test('TC-07 | Đăng nhập bạn đọc và kiểm tra đúng tài khoản', { tag: '@main-web' }, async ({ page, request }) => {
  const { user } = await session(request, 'READER');
  await openLogin(page);
  await loginForm(page, 'READER');
  await expect(page).toHaveURL(/\/dashboard$/);
  await expect(page.getByRole('heading', { name: /Xin chào/ })).toBeVisible();
  await page.goto(readerUrl() + '/profile');
  await expect(page.getByLabel('Họ và tên', { exact: true })).toHaveValue(user.fullName);
  await expect(page.getByText(user.email, { exact: true }).last()).toBeVisible();
});

test('TC-08 | Sai mật khẩu', { tag: '@main-web' }, async ({ page }) => {
  await openLogin(page);
  await page.getByPlaceholder('Email', { exact: true }).fill(credentials('READER').email);
  await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(randomUUID());
  await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
  await expect(page.getByRole('alert')).toHaveText('Email hoặc mật khẩu không đúng.');
  await expect(page).toHaveURL(/\/login$/);
});

test('TC-12 | Cập nhật họ tên và tải lại hồ sơ', { tag: '@main-web' }, async ({ page, request }) => {
  const reader = await session(request, 'READER');
  const fullName = newTitle();
  try {
    await openLogin(page);
    await loginForm(page, 'READER');
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.goto(readerUrl() + '/profile');
    const name = page.getByLabel('Họ và tên', { exact: true });
    await name.fill(fullName);
    const saved = page.waitForResponse(response =>
      response.request().method() === 'PATCH' && response.url() === api('/users/me'),
    );
    await page.getByRole('button', { name: 'Lưu thay đổi', exact: true }).click();
    expect((await saved).ok()).toBe(true);
    await page.reload();
    await expect(name).toHaveValue(fullName);
  } finally {
    await expect(await request.patch(api('/users/me'), {
      ...bearer(reader), data: { fullName: reader.user.fullName },
    })).toBeOK();
  }
});

test('TC-18 | Tìm không có kết quả', { tag: '@main-web' }, async ({ page }) => {
  await page.goto(readerUrl());
  const search = page.getByRole('textbox', { name: 'Tìm sách', exact: true });
  await search.fill(newTitle());
  await search.press('Enter');
  await expect(page.getByRole('heading', { name: 'Không tìm thấy sách phù hợp' })).toBeVisible();
});

test('TC-20 | Chi tiết sách không tồn tại', { tag: '@main-web' }, async ({ page }) => {
  await page.goto(readerUrl() + '/books/' + randomUUID());
  await expect(page.getByRole('heading', { name: 'Không tìm thấy sách', exact: true })).toBeVisible();
});

test('TC-29 | Bạn đọc không thể mượn khi sách hết bản', { tag: '@main-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const book = await createBook(request, admin, 0);
  try {
    await openLogin(page);
    await loginForm(page, 'READER');
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.goto(readerUrl() + '/books/' + book.id);
    await expect(page.getByRole('button', { name: 'Sách đã hết' })).toBeDisabled();
    const loaded = page.waitForResponse(response =>
      response.request().method() === 'GET' && new URL(response.url()).pathname === '/api/v1/users/me/loans',
    );
    await page.goto(readerUrl() + '/history');
    expect((await loaded).ok()).toBe(true);
    await expect(page.getByRole('heading', { name: 'Lịch sử mượn sách' })).toBeVisible();
    await expect(page.getByText(book.title, { exact: true })).toHaveCount(0);
  } finally {
    await retireBook(request, admin, book);
  }
});

test('TC-39 | Sách không có PDF hoặc nguồn Google Books', { tag: '@main-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const book = await createBook(request, admin);
  try {
    await page.goto(readerUrl() + '/books/' + book.id);
    await expect(page.getByRole('heading', { name: book.title, exact: true })).toBeVisible();
    await expect(page.getByRole('button', { name: 'Chưa có bản đọc thử', exact: true })).toBeDisabled();
  } finally {
    await retireBook(request, admin, book);
  }
});
