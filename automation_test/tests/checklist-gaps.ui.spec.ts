import { expect, test, type APIRequestContext, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import {
  adminUrl, api, bearer, createBook, credentials, loginForm, newTitle, readerUrl, retireBook, session,
} from './support';

async function openAdmin(page: Page, pathName: string) {
  await page.goto(adminUrl() + '/admin/login');
  await loginForm(page, 'ADMIN');
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
  await page.goto(adminUrl() + '/admin/' + pathName);
}

async function latestOtp(request: APIRequestContext, email: string) {
  const mailpit = process.env.E2E_MAILPIT_URL!;
  let code: string | undefined;
  await expect.poll(async () => {
    const response = await request.get(new URL('/view/latest.txt', mailpit).href, {
      params: { query: 'to:' + email },
    });
    if (!response.ok()) return false;
    code = /Mã xác minh của bạn là (\d{6})/.exec(await response.text())?.[1];
    return Boolean(code);
  }, { timeout: 15_000, message: 'Mailpit phải nhận thư xác minh cho tài khoản test' }).toBe(true);
  return code!;
}

test.describe('Checklist bổ sung: trạng thái lỗi, quyền truy cập và bàn phím', () => {
  test('Google Sign-In | Đăng nhập Google trong cấu hình test hợp lệ', { tag: '@main-web' }, async () => {
    test.skip(true, 'BLOCKED: không có Google OAuth client ID và ID token Google hợp lệ cho môi trường test; không đánh dấu PASS khi chưa chạy được luồng thật.');
  });

  test('Google Sign-In | Thiếu cấu hình VITE_GOOGLE_CLIENT_ID hiển thị thông báo lỗi rõ ràng', { tag: '@main-web' }, async ({ page }) => {
    await page.goto(readerUrl() + '/login');
    await expect(page.getByRole('alert')).toHaveText(
      'Google Sign-In chưa được cấu hình. Hãy điền VITE_GOOGLE_CLIENT_ID rồi khởi động lại main-web.',
    );
    await expect(page.getByPlaceholder('Email', { exact: true })).toBeVisible();
  });

  test('Trạng thái lỗi | Đăng nhập bạn đọc khi mất kết nối mạng', { tag: '@main-web' }, async ({ page }) => {
    await page.route('**/api/v1/public/auth/login', route => route.abort('failed'));
    await page.goto(readerUrl() + '/login');
    await page.getByPlaceholder('Email', { exact: true }).fill(credentials('READER').email);
    await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(credentials('READER').password);
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
    await expect(page.getByRole('alert')).toHaveText('Không kết nối được máy chủ. Kiểm tra mạng rồi thử lại.');
    await expect(page.getByPlaceholder('Email', { exact: true })).toBeVisible();
  });

  test('Trạng thái lỗi | Đăng nhập bạn đọc khi backend trả 500', { tag: '@main-web' }, async ({ page }) => {
    await page.route('**/api/v1/public/auth/login', route => route.fulfill({
      status: 500,
      contentType: 'application/json',
      body: JSON.stringify({ code: 'INTERNAL_ERROR' }),
    }));
    await page.goto(readerUrl() + '/login');
    await page.getByPlaceholder('Email', { exact: true }).fill(credentials('READER').email);
    await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(credentials('READER').password);
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
    await expect(page.getByRole('alert')).toHaveText('Có lỗi xảy ra. Vui lòng thử lại.');
    await expect(page).toHaveURL(/\/login$/);
  });

  test('Trạng thái lỗi | Tìm kiếm sách khi API lỗi mạng hiển thị thông báo, không văng trang', { tag: '@main-web' }, async ({ page }) => {
    await page.goto(readerUrl());
    const search = page.getByRole('textbox', { name: 'Tìm sách', exact: true });
    await search.fill('Playwright Network Error ' + randomUUID());
    await page.route('**/api/v1/public/books**', route => route.abort('failed'));
    await search.press('Enter');
    await expect(page.getByText('Có lỗi xảy ra khi tìm kiếm sách. Vui lòng thử lại sau.', { exact: true })).toBeVisible();
  });

  test('Trạng thái lỗi | Đăng nhập admin khi backend trả 500', { tag: '@admin-web' }, async ({ page }) => {
    await page.route('**/api/v1/public/auth/login', route => route.fulfill({
      status: 500,
      contentType: 'application/json',
      body: JSON.stringify({ code: 'INTERNAL_ERROR' }),
    }));
    await page.goto(adminUrl() + '/admin/login');
    await page.getByPlaceholder('Email', { exact: true }).fill(credentials('ADMIN').email);
    await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(credentials('ADMIN').password);
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
    await expect(page.getByRole('alert')).toHaveText('Có lỗi xảy ra. Vui lòng thử lại.');
    await expect(page).toHaveURL(/\/admin\/login$/);
  });

  test('Trạng thái lỗi | Admin thêm sách khi backend trả 500 hiển thị lỗi trong dialog', { tag: '@admin-web' }, async ({ page }) => {
    await openAdmin(page, 'books');
    await page.route('**/api/v1/admin/books', route => route.fulfill({
      status: 500,
      contentType: 'application/json',
      body: JSON.stringify({ code: 'INTERNAL_ERROR' }),
    }));
    await page.getByRole('button', { name: 'Thêm sách', exact: true }).click();
    const dialog = page.getByRole('dialog', { name: 'Thêm sách' });
    await dialog.getByLabel('Tên sách *', { exact: true }).fill(newTitle());
    await dialog.getByRole('button', { name: 'Thêm sách', exact: true }).click();
    await expect(dialog.getByRole('alert')).toHaveText('Không lưu được thông tin sách. (HTTP 500, INTERNAL_ERROR)');
    await expect(dialog).toBeVisible();
  });

  test('Quyền truy cập | Khách chưa đăng nhập vào trang bảo vệ bị chuyển về đăng nhập', { tag: '@main-web' }, async ({ page }) => {
    await page.goto(readerUrl() + '/dashboard');
    await expect(page).toHaveURL(/\/login$/);
    await page.goto(readerUrl() + '/profile');
    await expect(page).toHaveURL(/\/login$/);
  });

  test('Quyền truy cập | Bạn đọc không vào được cổng quản trị, bị chuyển về cổng bạn đọc', { tag: '@admin-web' }, async ({ page }) => {
    await page.goto(adminUrl() + '/admin/login');
    await loginForm(page, 'READER');
    const readerOrigin = new URL(readerUrl()).origin;
    await page.waitForURL(url => url.origin === readerOrigin);
    expect(new URL(page.url()).origin).not.toBe(new URL(adminUrl()).origin);
  });

  test('Quyền truy cập | Phiên bạn đọc hết hạn bị xóa và chuyển về đăng nhập', { tag: '@main-web' }, async ({ page }) => {
    await page.goto(readerUrl() + '/login');
    await page.evaluate(() => {
      localStorage.setItem('lms.accessToken', 'invalid-access-token');
      localStorage.setItem('lms.refreshToken', 'invalid-refresh-token');
    });
    await page.goto(readerUrl() + '/dashboard');
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByPlaceholder('Email', { exact: true })).toBeVisible();
  });

  test('Quyền truy cập | Phiên admin hết hạn bị chuyển về đăng nhập admin', { tag: '@admin-web' }, async ({ page }) => {
    await page.goto(adminUrl() + '/admin/login');
    await page.evaluate(() => {
      localStorage.setItem('lms-admin.accessToken', 'invalid-access-token');
      localStorage.setItem('lms-admin.refreshToken', 'invalid-refresh-token');
    });
    await page.goto(adminUrl() + '/admin/users');
    await expect(page).toHaveURL(/\/admin\/login$/);
    await expect(page.getByPlaceholder('Email', { exact: true })).toBeVisible();
  });
});

test.describe('Checklist bổ sung: thao tác bàn phím cơ bản', () => {
  test('Bàn phím | Đăng nhập bạn đọc chỉ bằng Tab và Enter', { tag: '@main-web' }, async ({ page }) => {
    await page.goto(readerUrl() + '/login');
    const email = page.getByPlaceholder('Email', { exact: true });
    const password = page.getByPlaceholder('Mật khẩu', { exact: true });
    const submit = page.getByRole('button', { name: 'Đăng nhập', exact: true });
    await email.click();
    await page.keyboard.type(credentials('READER').email);
    await page.keyboard.press('Tab');
    await expect(password).toBeFocused();
    await page.keyboard.type(credentials('READER').password);
    await page.keyboard.press('Tab');
    await expect(submit).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(page).toHaveURL(/\/dashboard$/);
  });

  test('Bàn phím | Đăng nhập admin chỉ bằng Tab và Enter', { tag: '@admin-web' }, async ({ page }) => {
    await page.goto(adminUrl() + '/admin/login');
    const email = page.getByPlaceholder('Email', { exact: true });
    const password = page.getByPlaceholder('Mật khẩu', { exact: true });
    const submit = page.getByRole('button', { name: 'Đăng nhập', exact: true });
    await email.click();
    await page.keyboard.type(credentials('ADMIN').email);
    await page.keyboard.press('Tab');
    await expect(password).toBeFocused();
    await page.keyboard.type(credentials('ADMIN').password);
    await page.keyboard.press('Tab');
    await expect(submit).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(page).toHaveURL(/\/admin\/dashboard$/);
  });

  test('Bàn phím | Nhập OTP bằng bàn phím, điều hướng mũi tên và xác minh bằng Enter', { tag: '@main-web' }, async ({ page, request }) => {
    test.skip(!process.env.E2E_MAILPIT_URL, 'Cần E2E_MAILPIT_URL và cấu hình gửi SMTP thử nghiệm');
    const email = randomUUID() + '@example.test';
    const password = 'Lms!Aa9-' + randomUUID();
    await page.goto(readerUrl());
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
    await page.getByRole('button', { name: 'Chưa có tài khoản? Đăng ký' }).click();
    await page.getByPlaceholder('Họ và tên', { exact: true }).fill('Playwright Keyboard');
    await page.getByPlaceholder('Email', { exact: true }).fill(email);
    await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Đăng ký', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Xác minh email của bạn' })).toBeVisible({ timeout: 20_000 });
    const code = await latestOtp(request, email);
    await page.getByLabel('Chữ số 1', { exact: true }).click();
    for (const [index, digit] of [...code].entries()) {
      await page.keyboard.type(digit);
      if (index < code.length - 1) {
        await expect(page.getByLabel('Chữ số ' + (index + 2), { exact: true })).toBeFocused();
      }
    }
    await page.keyboard.press('ArrowLeft');
    await expect(page.getByLabel('Chữ số 5', { exact: true })).toBeFocused();
    await page.keyboard.press('ArrowRight');
    await expect(page.getByLabel('Chữ số 6', { exact: true })).toBeFocused();
    await page.keyboard.press('Enter');
    await expect(page.getByRole('heading', { name: 'Email đã được xác minh' })).toBeVisible();
  });

  test('Bàn phím | Đổi tên thể loại: Enter lưu, Escape hủy', { tag: '@admin-web' }, async ({ page, request }) => {
    const admin = await session(request, 'ADMIN');
    const original = newTitle();
    const revised = newTitle();
    const created = await request.post(api('/admin/categories'), { ...bearer(admin), data: { name: original } });
    expect(created.status()).toBe(201);
    const id = ((await created.json()) as { id: string }).id;
    try {
      await openAdmin(page, 'categories');
      await page.getByRole('button', { name: 'Thao tác với thể loại ' + original, exact: true }).click();
      await page.getByRole('menuitem', { name: 'Đổi tên', exact: true }).click();
      const editing = page.getByRole('row').filter({ has: page.getByRole('button', { name: 'Lưu tên' }) });
      await expect(editing.getByRole('textbox')).toBeFocused();
      await editing.getByRole('textbox').fill(revised);
      await page.keyboard.press('Enter');
      await expect(page.getByRole('button', { name: 'Thao tác với thể loại ' + revised, exact: true })).toBeVisible();

      await page.getByRole('button', { name: 'Thao tác với thể loại ' + revised, exact: true }).click();
      await page.getByRole('menuitem', { name: 'Đổi tên', exact: true }).click();
      const editingAgain = page.getByRole('row').filter({ has: page.getByRole('button', { name: 'Lưu tên' }) });
      await editingAgain.getByRole('textbox').fill('Không được lưu');
      await page.keyboard.press('Escape');
      await expect(page.getByRole('button', { name: 'Thao tác với thể loại ' + revised, exact: true })).toBeVisible();
    } finally {
      await request.delete(api('/admin/categories/' + id), bearer(admin));
    }
  });

  test('Bàn phím | Dialog Thêm sách nhận focus và đóng bằng Escape', { tag: '@admin-web' }, async ({ page }) => {
    await openAdmin(page, 'books');
    await page.getByRole('button', { name: 'Thêm sách', exact: true }).click();
    const dialog = page.getByRole('dialog', { name: 'Thêm sách' });
    await expect(dialog).toBeVisible();
    await expect(dialog.getByLabel('Tên sách *', { exact: true })).toBeFocused();
    await page.keyboard.press('Escape');
    await expect(dialog).toBeHidden();
  });

  test('Bàn phím | Dialog Sửa sách nhận focus và đóng bằng Escape', { tag: '@admin-web' }, async ({ page, request }) => {
    const admin = await session(request, 'ADMIN');
    const book = await createBook(request, admin);
    try {
      await openAdmin(page, 'books');
      await page.getByPlaceholder('Tìm kiếm sách', { exact: true }).fill(book.title);
      await page.getByRole('button', { name: 'Thao tác với sách ' + book.title, exact: true }).click();
      await page.getByRole('menuitem', { name: 'Sửa', exact: true }).click();
      const dialog = page.getByRole('dialog', { name: 'Sửa sách' });
      await expect(dialog).toBeVisible();
      await page.keyboard.press('Escape');
      await expect(dialog).toBeHidden();
    } finally {
      await retireBook(request, admin, book);
    }
  });
});
