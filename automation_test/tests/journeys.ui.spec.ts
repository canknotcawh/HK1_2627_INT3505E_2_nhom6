import { expect, test, type Page } from '@playwright/test';
import { adminUrl, api, bearer, createBook, loginForm, readerUrl, retireBook, session } from './support';

function getResponse(page: Page, path: string) {
  return page.waitForResponse(response =>
    response.request().method() === 'GET' && new URL(response.url()).pathname === '/api/v1' + path,
  );
}

for (const path of ['/dashboard', '/explore', '/history', '/profile']) {
  test('Khách được yêu cầu đăng nhập khi mở ' + path, { tag: '@main-web' }, async ({ page }) => {
    await page.goto(readerUrl() + path);
    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByRole('button', { name: 'Đăng nhập', exact: true })).toBeVisible();
  });
}

test('TC-17 | Tìm theo từ khóa và mở đúng sách', { tag: '@main-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const book = await createBook(request, admin);
  try {
    const categories = getResponse(page, '/public/categories');
    await page.goto(readerUrl() + '/categories');
    expect((await categories).ok()).toBeTruthy();
    await expect(page.getByRole('heading', { name: 'Tất cả thể loại' })).toBeVisible();

    const search = page.getByLabel('Tìm kiếm sách', { exact: true });
    await search.fill(book.title);
    await search.press('Enter');
    await page.getByRole('heading', { name: book.title, exact: true }).click();
    await expect(page).toHaveURL(new RegExp('/books/' + book.id + '$'));
    await expect(page.getByRole('heading', { level: 1, name: book.title, exact: true })).toBeVisible();
    await expect(page.getByText('Đăng nhập để mượn', { exact: true })).toBeVisible();
  } finally {
    await retireBook(request, admin, book);
  }
});

test('TC-15 | Đăng xuất và chặn truy cập trang tổng quan', { tag: '@main-web' }, async ({ page }) => {
  await page.goto(readerUrl() + '/login');
  await loginForm(page, 'READER');
  await expect(page).toHaveURL(/\/dashboard$/);
  await expect(page.getByRole('heading', { name: /Xin chào/ })).toBeVisible();
  await page.reload();
  await expect(page.getByRole('heading', { name: /Xin chào/ })).toBeVisible();

  const loans = getResponse(page, '/users/me/loans');
  await page.goto(readerUrl() + '/history');
  expect((await loans).ok()).toBeTruthy();
  await expect(page.getByRole('heading', { name: 'Lịch sử mượn sách' })).toBeVisible();
  await page.goto(readerUrl() + '/explore');
  await expect(page).toHaveURL(/\/explore$/);
  await page.goto(readerUrl() + '/profile');
  await expect(page.getByRole('heading', { name: 'Thông tin cá nhân' })).toBeVisible();
  await page.getByRole('button', { name: 'Đăng xuất', exact: true }).click();
  await expect(page).toHaveURL(new URL('/', readerUrl()).href);
  await page.reload();
  await page.goto(readerUrl() + '/dashboard');
  await expect(page).toHaveURL(/\/login$/);
});

test('TC-28 | Mượn sách còn bản và kiểm tra lịch sử, tồn kho', { tag: '@main-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const book = await createBook(request, admin);
  let loanId: string | undefined;
  try {
    await page.goto(readerUrl() + '/login');
    await loginForm(page, 'READER');
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.goto(readerUrl() + '/books/' + book.id);
    await expect(page.getByText('2 còn / 2 tổng', { exact: true })).toBeVisible();
    await page.getByRole('button', { name: 'Mượn ngay', exact: true }).click();
    const [borrowed] = await Promise.all([
      page.waitForResponse(response =>
        response.request().method() === 'POST' && new URL(response.url()).pathname === '/api/v1/users/me/loans',
      ),
      page.getByRole('button', { name: 'Xác nhận mượn', exact: true }).click(),
    ]);
    expect(borrowed.status()).toBe(201);
    const loan = await borrowed.json() as { id: string; status: string };
    loanId = loan.id;
    expect(loan.status).toBe('ACTIVE');

    await page.goto(readerUrl() + '/history');
    await expect(page.getByText(book.title, { exact: true }).filter({ visible: true })).toBeVisible();
    await page.goto(readerUrl() + '/books/' + book.id);
    await expect(page.getByText('1 còn / 2 tổng', { exact: true })).toBeVisible();
  } finally {
    if (loanId) await expect(await request.patch(api('/admin/loans/' + loanId), { ...bearer(admin), data: { status: 'RETURNED' } })).toBeOK();
    await retireBook(request, admin, book);
  }
});

test('admin-web 1, 44 | Cổng admin báo tài khoản chưa có quyền', { tag: '@admin-web' }, async ({ page }) => {
  await page.goto(adminUrl() + '/admin/books');
  await expect(page).toHaveURL(/\/admin\/login$/);
  await loginForm(page, 'READER');
  await expect(page).toHaveURL(/\/admin\/login$/);
  await expect(page.getByRole('heading', { name: 'Tài khoản chưa có quyền quản trị' })).toBeVisible();
  await expect(page.getByText('Bạn không có quyền truy cập cổng quản trị.', { exact: true })).toBeVisible();
  await page.goto(adminUrl() + '/admin/books');
  await expect(page.getByRole('heading', { name: 'Tài khoản chưa có quyền quản trị' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Quản lý sách' })).toHaveCount(0);
  await page.goto(adminUrl() + '/admin/dashboard');
  await expect(page.getByRole('heading', { name: 'Tài khoản chưa có quyền quản trị' })).toBeVisible();
  await expect(page.getByRole('link', { name: 'Quản lý người dùng', exact: true })).toHaveCount(0);
  await page.goto(adminUrl() + '/admin/login');
  await page.getByRole('link', { name: 'Quay lại đăng nhập' }).click();
  await expect(page.getByRole('button', { name: 'Đăng nhập', exact: true })).toBeVisible();
});
