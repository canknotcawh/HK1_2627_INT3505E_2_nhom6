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
    const categories = getResponse(page, '/public/books/categories');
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

test('Các trang xác minh email, quên mật khẩu và báo cáo mở được', { tag: '@main-web' }, async ({ page }) => {
  await page.goto(readerUrl() + '/login');
  await page.getByRole('button', { name: 'Chưa có tài khoản? Đăng ký' }).click();
  await expect(page.getByPlaceholder('Họ và tên')).toBeVisible();
  await page.goto(readerUrl() + '/reset-password');
  await expect(page.getByRole('heading', { name: 'Quên mật khẩu' })).toBeVisible();
  await page.goto(readerUrl() + '/verify-email');
  await expect(page.getByRole('heading', { name: /xác minh/i })).toBeVisible();
  await page.goto(readerUrl() + '/complaint/results');
  await expect(page).toHaveURL(/\/complaint$/);
  await expect(page.getByRole('heading', { name: 'Báo cáo rò rỉ nội dung sách' })).toBeVisible();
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
    if (loanId) await expect(await request.post(api('/admin/loans/' + loanId + '/return'), bearer(admin))).toBeOK();
    await retireBook(request, admin, book);
  }
});

test('TC-16 | Cổng admin chặn tài khoản độc giả', { tag: '@admin-web' }, async ({ page }) => {
  await page.goto(adminUrl() + '/admin/books');
  await expect(page).toHaveURL(/\/admin\/login$/);
  await loginForm(page, 'READER');
  await expect(page).toHaveURL(new URL('/', readerUrl()).href);
  await page.goto(adminUrl() + '/admin/books');
  await expect(page.getByRole('heading', { name: 'Tài khoản chưa có quyền quản trị' })).toBeVisible();
  await expect(page.getByRole('heading', { name: 'Quản lý sách' })).toHaveCount(0);
});

test('Admin đăng nhập, mở các màn hình quản lý và đăng xuất', { tag: '@admin-web' }, async ({ page, request }) => {
  const reader = await session(request, 'READER');
  await page.goto(adminUrl() + '/admin/login');
  await loginForm(page, 'ADMIN');
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
  await expect(page.getByRole('heading', { name: 'Bảng điều khiển', exact: true })).toBeVisible();

  const screens = [
    ['users', 'Quản lý người dùng', '/admin/users'],
    ['users/' + reader.user.id, 'Chi tiết người dùng', '/admin/users/' + reader.user.id],
    ['books', 'Quản lý sách', '/admin/books'],
    ['reviews', 'Quản lý đánh giá', '/admin/reviews'],
    ['categories', 'Quản lý danh mục', '/admin/categories'],
    ['canary', 'Theo dõi bản đọc', '/admin/canary-tokens/groups'],
    ['loans', 'Quản lý mượn/trả', '/admin/loans'],
    ['return-requests', 'Yêu cầu trả sách', '/admin/loans'],
    ['logs', 'Truy vết rò rỉ', '/admin/book-preview-logs'],
    ['logs/ranking', 'Xếp hạng nghi vấn'],
    ['complaints', 'Khiếu nại', '/admin/complaints'],
  ];

  for (const [path, title, endpoint] of screens) {
    await test.step(title, async () => {
      const loaded = endpoint && getResponse(page, endpoint);
      await page.goto(adminUrl() + '/admin/' + path);
      if (loaded) expect((await loaded).ok(), endpoint).toBeTruthy();
      await expect(page.locator('header').getByRole('heading', { name: title, exact: true })).toBeVisible();
    });
  }

  await page.getByRole('button', { name: 'Đăng xuất' }).click();
  await expect(page).toHaveURL(/\/admin\/login$/);
});
