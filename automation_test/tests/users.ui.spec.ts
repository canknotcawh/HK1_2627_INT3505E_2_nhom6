import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { adminUrl, api, bearer, createBook, json, loginForm, readerUrl, retireBook, session } from './support';

test.describe('Tài khoản trên admin-web', () => {
  test.beforeEach(async ({ page }) => {
    await page.goto(adminUrl() + '/admin/login');
    await loginForm(page, 'ADMIN');
    await expect(page).toHaveURL(/\/admin\/dashboard$/);
  });

  test('admin-web 43 | Admin mở Quản lý người dùng sau khi đăng nhập', { tag: '@admin-web' }, async ({ page }) => {
    await page.getByRole('link', { name: 'Quản lý người dùng', exact: true }).click();
    await expect(page.getByPlaceholder('Tìm theo tên hoặc email')).toBeVisible();
  });

  test('admin-web 38 | Tra cứu tài khoản theo email và tên', { tag: '@admin-web' }, async ({ page, request }) => {
    const { user } = await session(request, 'TARGET');
    await page.goto(adminUrl() + '/admin/users');
    const search = page.getByPlaceholder('Tìm theo tên hoặc email');
    for (const query of [user.email, user.fullName]) {
      const result = page.waitForResponse(response => {
        const url = new URL(response.url());
        return url.pathname.endsWith('/admin/users') && url.searchParams.get('q') === query && response.ok();
      });
      await search.fill(query);
      await result;
      const row = page.getByRole('row').filter({ hasText: user.email });
      await expect(row.getByRole('link', { name: user.fullName, exact: true })).toBeVisible();
      await expect(row.getByText('Người dùng', { exact: true })).toBeVisible();
    }
    await page.getByRole('row').filter({ hasText: user.email }).getByRole('link', { name: user.fullName }).click();
    await expect(page).toHaveURL(new RegExp('/admin/users/' + user.id + '$'));
    await expect(page.getByRole('heading', { name: user.fullName })).toBeVisible();
    await expect(page.getByText(user.email, { exact: true }).first()).toBeVisible();
    await expect(page.getByText('Người dùng', { exact: true })).toBeVisible();
  });

  test('admin-web 39 | Tra cứu tài khoản không tồn tại', { tag: '@admin-web' }, async ({ page }) => {
    await page.goto(adminUrl() + '/admin/users');
    await page.getByPlaceholder('Tìm theo tên hoặc email').fill(randomUUID() + '@example.test');
    await expect(page.getByText('Không tìm thấy tài khoản phù hợp.', { exact: true })).toBeVisible();
  });

  for (const [id, action, label, undo, undoLabel] of [
    [40, { status: 'SUSPENDED' }, 'Tạm khóa', { status: 'ACTIVE' }, 'Mở khóa'],
    [41, { role: 'ADMIN' }, 'Cấp quyền admin', { role: 'USER' }, 'Thu hồi vai trò'],
  ] as const) {
    test(`admin-web ${id} | ${label} từ chi tiết người dùng`, { tag: '@admin-web' }, async ({ page, request, browser }) => {
      const admin = await session(request, 'ADMIN');
      const { user } = await session(request, 'TARGET');
      const path = '/admin/users/' + user.id;
      await page.goto(adminUrl() + path);
      const changed = page.waitForResponse(response =>
        response.request().method() === 'PATCH' && new URL(response.url()).pathname === '/api/v1' + path,
      );
      page.once('dialog', dialog => dialog.accept());
      await page.getByRole('button', { name: label, exact: true }).click();
      const response = await changed;
      expect(response.ok()).toBeTruthy();
      try {
        await expect(page.getByRole('status')).toContainText(label.toLowerCase(), { ignoreCase: true });
        await page.reload();
        await expect(page.getByRole('button', { name: undoLabel, exact: true })).toBeVisible();
        if ('status' in action) {
          await expect(page.getByText('Đã khóa', { exact: true })).toBeVisible();
          const reader = await browser.newPage();
          try {
            await reader.goto(readerUrl() + '/login');
            await loginForm(reader, 'TARGET');
            await expect(reader.getByRole('alert')).toHaveText('Tài khoản của bạn đang bị khóa (Suspended).');
          } finally {
            await reader.close();
          }
        } else {
          await expect(page.getByText('Admin', { exact: true })).toBeVisible();
          await page.getByRole('link', { name: 'Quay lại danh sách' }).click();
          await page.getByPlaceholder('Tìm theo tên hoặc email').fill(user.email);
          await expect(page.getByRole('row').filter({ hasText: user.email })).toContainText('Admin');
        }
      } finally {
        await expect(await request.patch(api(path), { ...bearer(admin), data: undo })).toBeOK();
      }
    });
  }
});

test('admin-web 42 | Admin dùng main-web như bạn đọc', { tag: '@admin-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const book = await createBook(request, admin);
  let loanId: string | undefined;
  try {
    const loan = await json<{ id: string }>(await request.post(api('/users/me/loans'), {
      ...bearer(admin), data: { bookId: book.id },
    }), 201);
    loanId = loan.id;

    await page.goto(readerUrl() + '/login');
    await loginForm(page, 'ADMIN');
    await expect(page).toHaveURL(readerUrl() + '/dashboard');
    await page.getByRole('link', { name: 'Lịch sử', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Lịch sử mượn sách' })).toBeVisible();
    await expect(page.getByText(book.title, { exact: true }).filter({ visible: true })).toBeVisible();
    await page.goto(readerUrl() + '/books/' + book.id);
    await expect(page.getByRole('heading', { name: book.title, exact: true })).toBeVisible();

    await page.goto(readerUrl() + '/profile');
    await expect(page.getByText(admin.user.email, { exact: true }).first()).toBeVisible();
    await page.getByRole('button', { name: 'Mở cổng quản trị', exact: true }).click();
    await expect(page).toHaveURL(adminUrl() + '/admin/dashboard');
  } finally {
    if (loanId) await expect(await request.patch(api('/admin/loans/' + loanId), { ...bearer(admin), data: { status: 'RETURNED' } })).toBeOK();
    await retireBook(request, admin, book);
  }
});
