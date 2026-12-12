import { expect, test, type Page } from '@playwright/test';
import { adminUrl, loginForm, readerUrl } from './support';

const readerMetrics = [
  ['Đang mượn', 'ACTIVE', 2],
  ['Chờ xác nhận', 'PENDING_RETURN', 1],
  ['Đã trả', 'RETURNED', 3],
  ['Quá hạn', 'OVERDUE', 4],
] as const;

for (const [index, [label, , value]] of readerMetrics.entries()) {
  test(`main-web ${57 + index} | Thẻ ${label}`, { tag: '@main-web' }, async ({ page }) => {
    const content = readerMetrics.flatMap(([, status, count]) =>
      Array.from({ length: count }, (_, i) => ({
        id: status + i, status, bookTitle: status + i,
        dueAt: '2099-01-02T00:00:00Z', borrowedAt: '2026-01-01T00:00:00Z',
      })),
    );
    await page.route('**/api/v1/users/me/loans?*', route => route.fulfill({ json: { content } }));
    await page.goto(readerUrl() + '/login');
    await loginForm(page, 'READER');
    await expect(page.getByText(label, { exact: true }).locator('..').getByRole('heading')).toHaveText(String(value));
  });
}

const ranked = (prefix: string) => Array.from({ length: 8 }, (_, i) => ({ name: prefix + (i + 1), count: 12 - i }));
const overview = {
  totalUsers: 24, totalAdmins: 3, activeBooks: 17, totalCopies: 10, availableCopies: 7,
  loansByStatus: { ACTIVE: 2, PENDING_RETURN: 3, OVERDUE: 4, RETURNED: 5, LOST: 6 },
  loansPerDay: [
    { date: '2026-01-02', borrowed: 4, returned: 1 },
    { date: '2026-01-03', borrowed: 2, returned: 3 },
  ],
  topCategories: ranked('Thể loại mẫu '), topBooks: ranked('Sách mẫu '),
};

test.describe('Bảng điều khiển admin-web', () => {
  test.beforeEach(async ({ page }) => {
    await page.route('**/api/v1/admin/stats/overview', route => route.fulfill({ json: overview }));
    await page.goto(adminUrl() + '/admin/login');
    await loginForm(page, 'ADMIN');
    await expect(page).toHaveURL(/\/admin\/dashboard$/);
  });

  const card = (page: Page, name: string) =>
    page.getByRole('heading', { name, exact: true }).locator('..');

  test('admin-web 32 | Lượt mượn và trả', { tag: '@admin-web' }, async ({ page }) => {
    const chart = card(page, 'Lượt mượn và trả');
    const plot = chart.getByRole('img', { name: /Biểu đồ lượt mượn và trả/ });
    await expect(chart).toContainText('30 ngày gần nhất: 6 lượt mượn, 4 lượt trả');
    await expect(chart.getByText('Lượt mượn', { exact: true })).toBeVisible();
    await expect(chart.getByText('Lượt trả', { exact: true })).toBeVisible();
    await plot.hover({ position: { x: 10, y: 20 } });
    await expect(chart).toContainText('02/01: 4 mượn, 1 trả');
    await plot.hover({ position: { x: (await plot.boundingBox())!.width - 10, y: 20 } });
    await expect(chart).toContainText('03/01: 2 mượn, 3 trả');
  });

  test('admin-web 33 | Trạng thái phiếu mượn', { tag: '@admin-web' }, async ({ page }) => {
    const chart = card(page, 'Trạng thái phiếu mượn');
    await expect(chart.getByRole('img', { name: 'phiếu mượn: 20' })).toBeVisible();
    await expect(chart.getByRole('listitem')).toHaveText([
      'Đang mượn2', 'Chờ xác nhận trả3', 'Quá hạn4', 'Đã trả5', 'Mất sách6',
    ]);
  });

  test('admin-web 34 | Sáu thẻ metric', { tag: '@admin-web' }, async ({ page }) => {
    for (const [label, value] of [
      ['Tổng người dùng', '24'], ['Quản trị viên', '3'], ['Đầu sách lưu hành', '17'],
      ['Đang mượn', '9'], ['Chờ xác nhận trả', '3'], ['Quá hạn', '4'],
    ]) {
      const metric = page.locator('p').filter({ hasText: new RegExp(`^${label}$`) }).locator('..');
      await expect(metric.getByRole('heading')).toHaveText(value);
    }
  });

  test('admin-web 35 | Tình trạng kho sách', { tag: '@admin-web' }, async ({ page }) => {
    const stock = card(page, 'Tình trạng kho sách');
    await expect(stock).toContainText('10 bản');
    await expect(stock).toContainText('Còn sẵn 7');
    await expect(stock).toContainText('Đang ngoài kệ 3');
    await expect(stock.getByText('70%', { exact: true })).toBeVisible();
    await expect(stock.getByRole('img', { name: '70% bản sách còn sẵn' }).locator('div')).toHaveAttribute('style', /width:\s*70%/);
  });

  for (const [id, title, items] of [
    [36, 'Thể loại nhiều sách nhất', overview.topCategories],
    [37, 'Sách được mượn nhiều nhất', overview.topBooks],
  ] as const) {
    test(`admin-web ${id} | ${title}`, { tag: '@admin-web' }, async ({ page }) => {
      const rows = card(page, title).getByRole('listitem');
      await expect(rows).toHaveCount(8);
      for (const [index, { name, count }] of items.entries()) {
        await expect(rows.nth(index)).toHaveAttribute('title', `${name}: ${count}`);
        await expect(rows.nth(index).getByText(String(count), { exact: true })).toBeVisible();
      }
    });
  }
});
