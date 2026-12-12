import { expect, test, type Page } from '@playwright/test';
import {
  adminUrl, api, bearer, createBook, json, loginForm, newTitle, readerUrl, retireBook, session, type Book,
} from './support';

async function openAdmin(page: Page, path: string) {
  await page.goto(adminUrl() + '/admin/login');
  await loginForm(page, 'ADMIN');
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
  await page.goto(adminUrl() + '/admin/' + path);
}

async function bookAction(page: Page, title: string, action: string) {
  await page.getByPlaceholder('Tìm kiếm sách', { exact: true }).fill(title);
  await page.getByRole('button', { name: 'Thao tác với sách ' + title, exact: true }).click();
  await page.getByRole('menuitem', { name: action, exact: true }).click();
}

test('TC-21 | Admin thêm, sửa tựa sách và bạn đọc tìm thấy tựa mới', { tag: '@admin-web' }, async ({ page, context, request }) => {
  const admin = await session(request, 'ADMIN');
  const title = newTitle();
  const revised = newTitle();
  let book: Book | undefined;
  try {
    await openAdmin(page, 'books');
    await page.getByRole('button', { name: 'Thêm sách', exact: true }).click();
    const form = page.getByRole('dialog', { name: 'Thêm sách' });
    await form.getByLabel('Tên sách *', { exact: true }).fill(title);
    await form.getByLabel('Tổng số bản *', { exact: true }).fill('2');
    const [created] = await Promise.all([
      page.waitForResponse(response => response.url() === api('/admin/books') && response.request().method() === 'POST'),
      form.getByRole('button', { name: 'Thêm sách', exact: true }).click(),
    ]);
    expect(created.status()).toBe(201);
    book = await created.json() as Book;
    await bookAction(page, title, 'Sửa');
    const edit = page.getByRole('dialog', { name: 'Sửa sách' });
    await edit.getByLabel('Tên sách *', { exact: true }).fill(revised);
    await edit.getByRole('button', { name: 'Lưu thay đổi', exact: true }).click();
    await expect(edit).toBeHidden();
    await page.getByPlaceholder('Tìm kiếm sách', { exact: true }).fill(revised);
    await expect(page.getByRole('button', { name: 'Thao tác với sách ' + revised, exact: true })).toBeVisible();

    const reader = await context.newPage();
    await reader.goto(readerUrl());
    const search = reader.getByRole('textbox', { name: 'Tìm sách', exact: true });
    await search.fill(revised);
    await search.press('Enter');
    await expect(reader.getByRole('heading', { name: revised, exact: true })).toBeVisible();
  } finally {
    if (book) await retireBook(request, admin, book);
  }
});

test('TC-22 | Số bản chỉnh trong cổng quản trị được lưu sau khi tải lại', { tag: '@admin-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const book = await createBook(request, admin);
  try {
    await openAdmin(page, 'books');
    await bookAction(page, book.title, 'Sửa');
    const edit = page.getByRole('dialog', { name: 'Sửa sách' });
    await edit.getByLabel('Tổng số bản *', { exact: true }).fill('3');
    await edit.getByLabel('Số bản có sẵn *', { exact: true }).fill('3');
    await edit.getByRole('button', { name: 'Lưu thay đổi', exact: true }).click();
    await expect(edit).toBeHidden();
    await page.reload();
    await bookAction(page, book.title, 'Sửa');
    await expect(edit.getByLabel('Tổng số bản *', { exact: true })).toHaveValue('3');
    await expect(edit.getByLabel('Số bản có sẵn *', { exact: true })).toHaveValue('3');
  } finally {
    await retireBook(request, admin, book);
  }
});

test('TC-23 | Ngừng lưu hành rồi khôi phục sách còn bản', { tag: '@admin-web' }, async ({ page, context, request }) => {
  const admin = await session(request, 'ADMIN');
  const book = await createBook(request, admin);
  try {
    await openAdmin(page, 'books');
    const reader = await context.newPage();
    await reader.goto(readerUrl() + '/login');
    await loginForm(reader, 'READER');
    await expect(reader).toHaveURL(/\/dashboard$/);
    const search = readerUrl() + '/search?q=' + encodeURIComponent(book.title);
    const changeStatus = async (action: string, status: 'RETIRED' | 'ACTIVE') => {
      page.once('dialog', dialog => dialog.accept());
      const [result] = await Promise.all([
        page.waitForResponse(response =>
          response.url() === api('/admin/books/' + book.id) && response.request().method() === 'PATCH'
          && response.request().postDataJSON().status === status,
        ),
        bookAction(page, book.title, action),
      ]);
      expect(result.ok()).toBe(true);
    };
    await changeStatus('Ngừng lưu hành', 'RETIRED');
    await reader.goto(search);
    await expect(reader.getByRole('heading', { name: 'Không tìm thấy sách phù hợp' })).toBeVisible();
    await changeStatus('Khôi phục', 'ACTIVE');
    await reader.reload();
    await reader.getByRole('heading', { name: book.title, exact: true }).click();
    await expect(reader.getByRole('button', { name: 'Mượn ngay', exact: true })).toBeEnabled();
  } finally {
    await retireBook(request, admin, book);
  }
});

test('TC-25 và TC-27 | Thêm, đổi tên rồi xóa thể loại rỗng', { tag: '@admin-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const original = newTitle();
  const revised = newTitle();
  let id: string | undefined;
  try {
    await openAdmin(page, 'categories');
    const input = page.getByPlaceholder('Tên thể loại mới', { exact: true });
    await input.fill(original);
    const [created] = await Promise.all([
      page.waitForResponse(response => response.url() === api('/admin/categories') && response.request().method() === 'POST'),
      input.press('Enter'),
    ]);
    expect(created.status()).toBe(201);
    id = ((await created.json()) as { id: string }).id;
    await page.getByRole('button', { name: 'Thao tác với thể loại ' + original, exact: true }).click();
    await page.getByRole('menuitem', { name: 'Đổi tên', exact: true }).click();
    const editing = page.getByRole('row').filter({ has: page.getByRole('button', { name: 'Lưu tên' }) });
    await editing.getByRole('textbox').fill(revised);
    await editing.getByRole('button', { name: 'Lưu tên' }).click();
    const actions = page.getByRole('button', { name: 'Thao tác với thể loại ' + revised, exact: true });
    await expect(actions).toBeVisible();
    await page.reload();
    await actions.click();
    page.once('dialog', dialog => dialog.accept());
    const [deleted] = await Promise.all([
      page.waitForResponse(response =>
        response.url() === api('/admin/categories/' + id) && response.request().method() === 'DELETE',
      ),
      page.getByRole('menuitem', { name: 'Xóa', exact: true }).click(),
    ]);
    expect(deleted.status()).toBe(204);
    id = undefined;
    const loaded = page.waitForResponse(response =>
      response.url() === api('/admin/categories') && response.request().method() === 'GET',
    );
    await page.reload();
    expect((await loaded).ok()).toBe(true);
    await expect(actions).toHaveCount(0);
  } finally {
    if (id) await expect(await request.delete(api('/admin/categories/' + id), bearer(admin))).toBeOK();
  }
});

test('main-web 19, 55 | Tìm thể loại theo tên và lọc sách', { tag: '@main-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const auth = bearer(admin);
  const topic = newTitle();
  const other = newTitle();
  const books: Book[] = [];
  try {
    for (const category of [topic, other]) {
      books.push(await json<Book>(await request.post(api('/admin/books'), {
        ...auth, data: { title: newTitle(), categories: [category], totalCopies: 1 },
      }), 201));
    }
    await page.goto(readerUrl() + '/categories');
    const filter = page.getByPlaceholder('Lọc thể loại theo tên…', { exact: true });
    await filter.fill(topic.slice(11));
    await expect(page.getByText(topic, { exact: true })).toBeVisible();
    await expect(page.getByText(other, { exact: true })).toHaveCount(0);
    await page.getByText(topic, { exact: true }).click();
    await expect(page.getByRole('heading', { name: books[0].title, exact: true })).toBeVisible();
    await expect(page.getByText(books[1].title, { exact: true })).toHaveCount(0);
    await page.goBack();
    await filter.clear();
    await expect(page.getByText(topic, { exact: true })).toBeVisible();
    await expect(page.getByText(other, { exact: true })).toBeVisible();
  } finally {
    for (const book of books) await retireBook(request, admin, book);
  }
});

test('TC-63 | Đối chiếu chỉ số tổng quan với sách và lượt mượn mẫu', { tag: '@admin-web' }, async ({ page, request }) => {
  type Overview = { totalUsers: number; activeBooks: number; loansByStatus: Record<string, number> };
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const baseline = await json<Overview>(await request.get(api('/admin/stats/overview'), bearer(admin)));
  const book = await createBook(request, admin);
  let loanId: string | undefined;
  try {
    const loan = await json<{ id: string }>(await request.post(api('/users/me/loans'), {
      ...bearer(reader), data: { bookId: book.id },
    }), 201);
    loanId = loan.id;
    await openAdmin(page, 'dashboard');
    const kpi = (label: string) => page.getByText(label, { exact: true })
      .locator('..').getByRole('heading', { level: 3 });
    const onLoan = ['ACTIVE', 'OVERDUE', 'PENDING_RETURN']
      .reduce((sum, status) => sum + (baseline.loansByStatus[status] ?? 0), 0);
    await expect(kpi('Tổng người dùng')).toHaveText(String(baseline.totalUsers));
    await expect(kpi('Đầu sách lưu hành')).toHaveText((baseline.activeBooks + 1).toLocaleString('vi-VN'));
    await expect(kpi('Đang mượn')).toHaveText(String(onLoan + 1));
  } finally {
    if (loanId) await expect(await request.patch(api('/admin/loans/' + loanId), { ...bearer(admin), data: { status: 'RETURNED' } })).toBeOK();
    await retireBook(request, admin, book);
  }
});

test('TC-60 | Giao diện hiển thị lỗi 503 khi xếp hạng nghi vấn', { tag: '@admin-web' }, async ({ page }) => {
  const message = 'Dịch vụ phân tích không khả dụng';
  await page.route('**/api/v1/admin/leak-investigations', async route => {
    if (route.request().method() !== 'POST') return route.continue();
    await route.fulfill({ status: 503, json: { code: 'LEAK_PREDICTION_UNREACHABLE', message } });
  });
  await openAdmin(page, 'logs/ranking?bookId=00000000-0000-4000-8000-000000000001');
  await page.getByRole('button', { name: 'Xếp hạng nghi vấn', exact: true }).click();
  await expect(page.getByRole('alert')).toContainText(message);
  await expect(page.getByRole('region', { name: 'Nhận định tổng hợp' })).toHaveCount(0);
});
