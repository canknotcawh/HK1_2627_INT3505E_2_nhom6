/** Đường dẫn sang trang xếp hạng cho một cuốn sách (từ kết quả truy vết). */
export function rankingPath(options: { bookId: string; bookTitle?: string | null; tokenId?: string | null; pageNumber?: number | null }) {
  const params = new URLSearchParams({ bookId: options.bookId });
  if (options.bookTitle) params.set("bookTitle", options.bookTitle);
  if (options.tokenId) params.set("tokenId", options.tokenId);
  if (options.pageNumber != null) params.set("page", String(options.pageNumber));
  return `/admin/logs/ranking?${params.toString()}`;
}
