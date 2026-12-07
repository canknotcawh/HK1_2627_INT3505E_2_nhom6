import { expect, test, type APIRequestContext } from '@playwright/test';
import { api, bearer, createBook, json, loginForm, readerUrl, retireBook, session } from './support';

type Loan = { id: string; borrowedAt: string; dueAt: string };

async function borrow(request: APIRequestContext, account: 'READER' | 'TARGET', bookId: string) {
  const user = await session(request, account);
  return json<Loan>(await request.post(api('/users/me/loans'), {
    ...bearer(user), data: { bookId },
  }), 201);
}

test('main-web 54 | Xem đánh giá công khai của độc giả khác', { tag: '@main-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const author = await session(request, 'TARGET');
  const book = await createBook(request, admin);
  let activeLoan: string | undefined;
  let reviewId: string | undefined;
  const comment = 'Nhận xét từ độc giả khác';
  try {
    activeLoan = (await borrow(request, 'TARGET', book.id)).id;
    await expect(await request.patch(api('/admin/loans/' + activeLoan), { ...bearer(admin), data: { status: 'RETURNED' } })).toBeOK();
    activeLoan = undefined;
    const review = await json<{ id: string }>(await request.post(api('/users/me/reviews'), {
      ...bearer(author), data: { bookId: book.id, rating: 4, comment },
    }), 201);
    reviewId = review.id;

    await page.goto(readerUrl() + '/login');
    await loginForm(page, 'READER');
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.goto(readerUrl() + '/books/' + book.id);
    const reviewCard = page.getByText(comment, { exact: true }).locator('..');
    await expect(reviewCard.getByText(author.user.fullName, { exact: true })).toBeVisible();
    await expect(reviewCard.getByRole('img').locator('svg.fill-amber-400')).toHaveCount(4);
  } finally {
    if (reviewId) expect((await request.delete(api('/admin/reviews/' + reviewId), bearer(admin))).status()).toBe(204);
    if (activeLoan) await expect(await request.patch(api('/admin/loans/' + activeLoan), { ...bearer(admin), data: { status: 'RETURNED' } })).toBeOK();
    await retireBook(request, admin, book);
  }
});

test('main-web 56 | Xem đúng lịch sử mượn của tài khoản', { tag: '@main-web' }, async ({ page, request }) => {
  const admin = await session(request, 'ADMIN');
  const auth = bearer(admin);
  const books = [];
  const activeLoans = new Set<string>();
  try {
    for (let i = 0; i < 3; i++) books.push(await createBook(request, admin));
    const [activeBook, returnedBook, otherBook] = books;
    const active = await borrow(request, 'READER', activeBook.id);
    activeLoans.add(active.id);
    const returned = await borrow(request, 'READER', returnedBook.id);
    activeLoans.add(returned.id);
    await expect(await request.patch(api('/admin/loans/' + returned.id), { ...auth, data: { status: 'RETURNED' } })).toBeOK();
    activeLoans.delete(returned.id);
    activeLoans.add((await borrow(request, 'TARGET', otherBook.id)).id);

    await page.goto(readerUrl() + '/login');
    await loginForm(page, 'READER');
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.getByRole('link', { name: 'Lịch sử', exact: true }).click();
    for (const [book, loan, status] of [[activeBook, active, 'Đang mượn'], [returnedBook, returned, 'Đã trả']] as const) {
      const row = page.getByRole('row').filter({ hasText: book.title });
      await expect(row.getByRole('cell', { name: status, exact: true })).toBeVisible();
      const dates = await page.evaluate(
        values => values.map(value => new Date(value).toLocaleDateString('vi-VN')),
        [loan.borrowedAt, loan.dueAt],
      );
      await expect(row.getByRole('cell').nth(1)).toHaveText(dates[0]);
      await expect(row.getByRole('cell').nth(2)).toHaveText(dates[1]);
    }
    await expect(page.getByText(otherBook.title, { exact: true })).toHaveCount(0);
  } finally {
    for (const id of activeLoans) await expect(await request.patch(api('/admin/loans/' + id), { ...auth, data: { status: 'RETURNED' } })).toBeOK();
    for (const book of books) await retireBook(request, admin, book);
  }
});
