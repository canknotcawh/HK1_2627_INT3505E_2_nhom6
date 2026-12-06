import { expect, test } from '@playwright/test';
import { api, bearer, json, session } from './support';

type Analysis = {
  window: { book_id: string };
  model: string;
  image_signals: { page_number: number | null; captured_at: string | null };
  ranked_suspects: {
    direct_match: boolean;
    user_id: string;
    evidence: { kind: string }[];
  }[];
};

test('TC-57, TC-58 và TC-59 | Phân tích AI trên fixture thật và đọc kết quả đã lưu', async ({ request }) => {
  const bookId = process.env.E2E_AI_BOOK_ID;
  const tokenId = process.env.E2E_AI_CANARY_TOKEN_ID;
  const pageNumber = Number(process.env.E2E_AI_PAGE_NUMBER);
  const capturedAt = Date.parse(process.env.E2E_AI_CAPTURED_AT ?? '');
  test.skip(!bookId || !tokenId || !Number.isInteger(pageNumber) || pageNumber < 1 || !Number.isFinite(capturedAt),
    'Cần cấu hình AI và phiên đọc thử nghiệm đã ghi nhận dữ liệu trang và thời điểm.');
  test.setTimeout(220_000);

  const admin = await session(request, 'ADMIN');
  const auth = bearer(admin);
  const data = {
    book_id: bookId, direct_match_token_id: tokenId,
    from: new Date(capturedAt - 60 * 60_000).toISOString(),
    to: new Date(capturedAt + 60 * 60_000).toISOString(),
  };
  const analyze = (signals: { page_number?: number; captured_at?: string }) =>
    request.post(api('/admin/leak-predictions/analyze'), { ...auth, timeout: 100_000, data: { ...data, ...signals } });

  const withSignals = await analyze({ page_number: pageNumber, captured_at: new Date(capturedAt).toISOString() });
  const featured = await json<Analysis>(withSignals);
  expect(featured.window.book_id).toBe(bookId);
  expect(featured.model).toBeTruthy();
  expect(featured.image_signals.page_number).toBe(pageNumber);
  expect(Date.parse(featured.image_signals.captured_at ?? '')).toBe(capturedAt);
  const matched = featured.ranked_suspects.find(suspect => suspect.direct_match);
  expect(matched?.evidence.map(item => item.kind)).toEqual(expect.arrayContaining(['viewed-page', 'near-capture-time']));

  const withoutSignals = await json<Analysis>(await analyze({}));
  expect(withoutSignals.image_signals).toEqual({ page_number: null, captured_at: null });
  const sameReader = withoutSignals.ranked_suspects.find(suspect => suspect.user_id === matched?.user_id);
  expect(sameReader?.direct_match).toBe(true);
  const kinds = sameReader?.evidence.map(item => item.kind);
  expect(kinds).not.toContain('viewed-page');
  expect(kinds).not.toContain('near-capture-time');

  const location = withSignals.headers().location ?? '';
  expect(location).toMatch(/^\/api\/v1\/admin\/leak-predictions\/investigations\/[\w-]+$/);
  const history = await json<{ result: Analysis }>(await request.get(new URL(location, api('/')).href, auth));
  expect(history.result).toEqual(featured);
});
