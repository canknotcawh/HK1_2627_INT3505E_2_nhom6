import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { api, bearer, createBook, json, newTitle, retireBook, session, type Book, type ResultPage } from './support';

interface Loan {
  id: string;
  status: string;
  dueAt: string;
  renewedCount: number;
}

interface Review {
  id: string;
  rating: number;
  comment: string;
}

test('TC-18 và TC-20 | Tìm kiếm rỗng và sách không tồn tại', async ({ request }) => {
  const path = '/public/books';
  const results = await json<ResultPage<Book>>(await request.get(api(path), { params: { q: newTitle() } }));
  expect(results.content).toEqual([]);
  expect(await json(await request.get(api(path + '/' + randomUUID())), 404))
    .toMatchObject({ code: 'BOOK_NOT_FOUND' });
});

test('TC-29 và TC-30 | Hai độc giả tranh bản cuối, hết bản sau khi mượn', async ({ request }) => {
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const target = await session(request, 'TARGET');
  expect(reader.user.id).not.toBe(target.user.id);
  const book = await createBook(request, admin, 1);
  const path = api('/users/me/loans');
  const loanIds: string[] = [];
  try {
    const borrow = (user: typeof reader) => request.post(path, {
      ...bearer(user), data: { bookId: book.id },
    });
    const responses = await Promise.all([borrow(reader), borrow(target)]);
    for (const response of responses.filter(item => item.status() === 201)) {
      const loan = await json<Loan>(response, 201);
      loanIds.push(loan.id);
      expect(loan.status).toBe('ACTIVE');
    }
    expect(responses.map(response => response.status()).sort()).toEqual([201, 422]);
    const loser = responses[0].status() === 422 ? reader : target;
    const retry = await borrow(loser);
    if (retry.status() === 201) loanIds.push((await json<Loan>(retry, 201)).id);
    expect(await json(retry, 422)).toMatchObject({ code: 'NO_COPIES_AVAILABLE' });
    expect(await json<Book>(await request.get(api('/public/books/' + book.id))))
      .toMatchObject({ availableCopies: 0 });
  } finally {
    for (const id of loanIds) {
      await expect(await request.patch(api('/admin/loans/' + id), { ...bearer(admin), data: { status: 'RETURNED' } })).toBeOK();
    }
    await retireBook(request, admin, book);
  }
});

test('TC-21, TC-22, TC-23 | API quản lý sách, số bản và lưu hành', async ({ request }) => {
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const auth = bearer(admin);
  const book = await createBook(request, admin);
  const path = '/admin/books/' + book.id;
  const publicPath = '/public/books/' + book.id;
  try {
    const title = newTitle();
    const updated = await json<Book>(await request.put(api(path), {
      ...auth, data: { title, totalCopies: 2 },
    }));
    expect(updated.title).toBe(title);
    const counts = await json<Book>(await request.patch(api(path + '/copies'), {
      ...auth, data: { totalCopies: 3, availableCopies: 3 },
    }));
    expect(counts.availableCopies).toBe(3);

    await retireBook(request, admin, book);
    expect(await json(await request.post(api('/users/me/loans'), {
      ...bearer(reader), data: { bookId: book.id },
    }), 422)).toMatchObject({ code: 'BOOK_RETIRED' });
    const search = async () => json<ResultPage<Book>>(await request.get(api('/public/books'), { params: { q: title } }));
    expect((await search()).content).not.toEqual(expect.arrayContaining([expect.objectContaining({ id: book.id })]));
    await expect(await request.patch(api(path), { ...auth, data: { status: 'ACTIVE' } })).toBeOK();
    expect(await json<Book>(await request.get(api(publicPath)))).toMatchObject({ id: book.id, title, availableCopies: 3 });
  } finally {
    await retireBook(request, admin, book);
  }
});

test('TC-28, TC-31, TC-32, TC-33, TC-34, TC-44, TC-45, TC-46, TC-47, TC-48 | API mượn trả và đánh giá', async ({ request }) => {
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const userAuth = bearer(reader);
  const adminAuth = bearer(admin);
  const book = await createBook(request, admin);
  const publicPath = '/public/books/' + book.id;
  const reviewPath = '/users/me/reviews';
  let loanId: string | undefined;
  let reviewId: string | undefined;
  try {
    const eligibility = async () => json<{ eligible: boolean }>(
      await request.get(api('/users/me/books/' + book.id + '/review-eligibility'), userAuth),
    );
    expect((await eligibility()).eligible).toBe(false);
    expect(await json(await request.post(api(reviewPath), {
      ...userAuth, data: { bookId: book.id, rating: 4, comment: 'Chưa đủ điều kiện' },
    }), 403)).toMatchObject({ code: 'REVIEW_NOT_ELIGIBLE' });
    const loan = await json<Loan>(await request.post(api('/users/me/loans'), {
      ...userAuth, data: { bookId: book.id },
    }), 201);
    loanId = loan.id;
    expect(loan.status).toBe('ACTIVE');
    const userLoan = '/users/me/loans/' + loan.id;
    const adminLoan = '/admin/loans/' + loan.id;
    expect((await json<Book>(await request.get(api(publicPath)))).availableCopies).toBe(1);

    const renewed = await json<Loan>(await request.post(api(userLoan + '/renewals'), userAuth), 201);
    expect(renewed.renewedCount).toBe(1);
    expect(Date.parse(renewed.dueAt)).toBeGreaterThan(Date.parse(loan.dueAt));
    expect((await request.post(api(userLoan + '/renewals'), userAuth)).status()).toBe(409);
    expect((await json<Loan>(await request.put(api(userLoan + '/return-request'), userAuth))).status).toBe('PENDING_RETURN');
    expect((await json<Loan>(await request.delete(api(adminLoan + '/return-request'), adminAuth))).status).toBe('ACTIVE');
    expect((await json<Loan>(await request.put(api(userLoan + '/return-request'), userAuth))).status).toBe('PENDING_RETURN');
    expect((await json<Loan>(await request.patch(api(adminLoan), { ...adminAuth, data: { status: 'RETURNED' } }))).status).toBe('RETURNED');
    loanId = undefined;
    expect((await json<Book>(await request.get(api(publicPath)))).availableCopies).toBe(2);
    expect((await eligibility()).eligible).toBe(true);

    const review = await json<Review>(await request.post(api(reviewPath), {
      ...userAuth, data: { bookId: book.id, rating: 4, comment: 'Đánh giá Playwright' },
    }), 201);
    reviewId = review.id;
    const revision = { rating: 5, comment: 'Đã cập nhật đánh giá' };
    const updated = await json<Review>(await request.put(api('/users/me/reviews/' + review.id), { ...userAuth, data: revision }));
    expect(updated).toMatchObject(revision);
    const publicReviews = async () => (await json<ResultPage<Review>>(await request.get(api(publicPath + '/reviews'))))
      .content.map(item => item.id);
    expect(await publicReviews()).toContain(review.id);
    await expect(await request.patch(api('/admin/reviews/' + review.id), { ...adminAuth, data: { status: 'HIDDEN_BY_ADMIN' } })).toBeOK();
    expect(await publicReviews()).not.toContain(review.id);
    await expect(await request.patch(api('/admin/reviews/' + review.id), { ...adminAuth, data: { status: 'VISIBLE' } })).toBeOK();
    expect(await publicReviews()).toContain(review.id);
    expect((await request.delete(api('/users/me/reviews/' + review.id), userAuth)).status()).toBe(204);
    reviewId = undefined;
    expect(await publicReviews()).not.toContain(review.id);
    const moderated = await json<Review>(await request.post(api(reviewPath), {
      ...userAuth, data: { bookId: book.id, rating: 3, comment: 'Đánh giá chờ admin xóa' },
    }), 201);
    reviewId = moderated.id;
    expect((await request.delete(api('/admin/reviews/' + moderated.id), adminAuth)).status()).toBe(204);
    reviewId = undefined;
    expect(await publicReviews()).not.toContain(moderated.id);
  } finally {
    if (reviewId) await expect(await request.delete(api('/admin/reviews/' + reviewId), adminAuth)).toBeOK();
    if (loanId) await expect(await request.patch(api('/admin/loans/' + loanId), { ...adminAuth, data: { status: 'RETURNED' } })).toBeOK();
    await retireBook(request, admin, book);
  }
});

test('TC-36 | API báo mất và tìm lại', async ({ request }) => {
  const admin = await session(request, 'ADMIN');
  const reader = await session(request, 'READER');
  const book = await createBook(request, admin);
  const auth = bearer(admin);
  let loan: Loan | undefined;
  try {
    loan = await json<Loan>(await request.post(api('/users/me/loans'), {
      ...bearer(reader), data: { bookId: book.id },
    }), 201);
    const path = '/admin/loans/' + loan.id;
    loan = await json<Loan>(await request.patch(api(path), { ...auth, data: { status: 'LOST' } }));
    expect(loan.status).toBe('LOST');
    loan = await json<Loan>(await request.patch(api(path), { ...auth, data: { status: 'RETURNED' } }));
    expect(loan.status).toBe('RETURNED');
    expect((await json<Book>(await request.get(api('/public/books/' + book.id)))).availableCopies).toBe(2);
  } finally {
    if (loan && loan.status !== 'RETURNED') {
      await expect(await request.patch(api('/admin/loans/' + loan.id), { ...auth, data: { status: 'RETURNED' } })).toBeOK();
    }
    await retireBook(request, admin, book);
  }
});

test('TC-19, TC-25, TC-26, TC-27 | API lọc, đổi tên, gộp và xóa thể loại', async ({ request }) => {
  interface Category { id: string; name: string }
  const auth = bearer(await session(request, 'ADMIN'));
  const path = '/admin/categories';
  const create = () => request.post(api(path), { ...auth, data: { name: newTitle() } })
    .then(response => json<Category>(response, 201));
  const source = await create();
  let sourceExists = true;
  let target: Category | undefined;
  let book: Book | undefined;
  try {
    target = await create();
    const name = newTitle();
    expect(await json<Category>(await request.put(api(path + '/' + source.id), {
      ...auth, data: { name },
    }))).toMatchObject({ id: source.id, name });
    book = await json<Book>(await request.post(api('/admin/books'), {
      ...auth, data: { title: newTitle(), totalCopies: 1, categories: [name] },
    }), 201);
    const filter = async (category: string) => (await json<ResultPage<Book>>(
      await request.get(api('/public/books'), { params: { category, q: book!.title } }),
    )).content.map(item => item.id);
    expect(await filter(name)).toEqual([book.id]);
    expect(await filter(target.name)).toEqual([]);
    await expect(await request.post(api('/admin/category-merges'), {
      ...auth, data: { sourceId: source.id, targetId: target.id },
    })).toBeOK();
    sourceExists = false;
    const categories = await json<Category[]>(await request.get(api(path), auth));
    expect(categories.map(item => item.id)).toContain(target.id);
    expect(categories.map(item => item.id)).not.toContain(source.id);
    expect(await filter(target.name)).toEqual([book.id]);
    expect(await json(await request.get(api('/public/books/' + book.id))))
      .toMatchObject({ categories: [target.name] });
    await expect(await request.put(api('/admin/books/' + book.id), {
      ...auth, data: { title: book.title, totalCopies: 1, categories: [] },
    })).toBeOK();
  } finally {
    if (book) await expect(await request.patch(api('/admin/books/' + book.id), { ...auth, data: { status: 'RETIRED' } })).toBeOK();
    if (sourceExists) await expect(await request.delete(api(path + '/' + source.id), auth)).toBeOK();
    if (target) {
      expect((await request.delete(api(path + '/' + target.id), auth)).status()).toBe(204);
      const remaining = await json<Category[]>(await request.get(api(path), auth));
      expect(remaining.map(item => item.id)).not.toContain(target.id);
    }
  }
});
