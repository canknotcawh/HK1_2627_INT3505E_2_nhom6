import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { adminUrl, api, bearer, loginForm, readerUrl, session } from './support';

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
      await expect(page.getByRole('row').filter({ hasText: user.email })).toContainText(user.fullName);
    }
    await page.getByRole('row').filter({ hasText: user.email }).getByRole('link', { name: user.fullName }).click();
    await expect(page).toHaveURL(new RegExp('/admin/users/' + user.id + '$'));
    await expect(page.getByRole('heading', { name: user.fullName })).toBeVisible();
  });

  test('admin-web 39 | Tra cứu tài khoản không tồn tại', { tag: '@admin-web' }, async ({ page }) => {
    await page.goto(adminUrl() + '/admin/users');
    await page.getByPlaceholder('Tìm theo tên hoặc email').fill(randomUUID() + '@example.test');
    await expect(page.getByText('Không tìm thấy tài khoản phù hợp.', { exact: true })).toBeVisible();
  });

  for (const [id, action, label, undo, undoLabel] of [
    [40, 'suspend', 'Tạm khóa', 'reactivate', 'Mở khóa'],
    [41, 'promote', 'Cấp quyền admin', 'demote', 'Hạ quyền admin'],
  ] as const) {
    test(`admin-web ${id} | ${label} từ chi tiết người dùng`, { tag: '@admin-web' }, async ({ page, request, browser }) => {
      const admin = await session(request, 'ADMIN');
      const { user } = await session(request, 'TARGET');
      const path = '/admin/users/' + user.id;
      await page.goto(adminUrl() + path);
      const changed = page.waitForResponse(response =>
        response.request().method() === 'POST' && new URL(response.url()).pathname.endsWith(path + '/' + action),
      );
      page.once('dialog', dialog => dialog.accept());
      await page.getByRole('button', { name: label, exact: true }).click();
      const response = await changed;
      expect(response.ok()).toBeTruthy();
      try {
        await expect(page.getByRole('status')).toContainText(label.toLowerCase(), { ignoreCase: true });
        await page.reload();
        await expect(page.getByRole('button', { name: undoLabel, exact: true })).toBeVisible();
        if (action === 'suspend') {
          const reader = await browser.newPage();
          try {
            await reader.goto(readerUrl() + '/login');
            await loginForm(reader, 'TARGET');
            await expect(reader.getByRole('alert')).toHaveText('Tài khoản của bạn đang bị khóa (Suspended).');
          } finally {
            await reader.close();
          }
        } else {
          await page.getByRole('link', { name: 'Quay lại danh sách' }).click();
          await page.getByPlaceholder('Tìm theo tên hoặc email').fill(user.email);
          await expect(page.getByRole('row').filter({ hasText: user.email })).toContainText('Admin');
        }
      } finally {
        await expect(await request.post(api(path + '/' + undo), bearer(admin))).toBeOK();
      }
    });
  }
});

test('admin-web 42 | Admin dùng main-web như bạn đọc', { tag: '@admin-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  await page.goto(readerUrl() + '/login');
  await loginForm(page, 'ADMIN');
  await expect(page).toHaveURL(readerUrl() + '/dashboard');
  await page.getByRole('link', { name: 'Lịch sử', exact: true }).click();
  await expect(page.getByRole('heading', { name: 'Lịch sử mượn sách' })).toBeVisible();
  await page.goto(readerUrl() + '/profile');
  await expect(page.getByText(admin.user.email, { exact: true }).first()).toBeVisible();
  await page.getByRole('button', { name: 'Mở cổng quản trị', exact: true }).click();
  await expect(page).toHaveURL(adminUrl() + '/admin/dashboard');
});
