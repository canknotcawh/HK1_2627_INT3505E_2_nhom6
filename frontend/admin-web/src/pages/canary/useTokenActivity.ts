import { useCallback, useState } from "react";
import apiClient from "../../lib/api-client";
import type { Page } from "../../lib/page";
import { actionErrorMessage } from "../../lib/http-errors";
import type { AccessRow, ReadingEventRow, TokenSummary } from "./shared";

/** Lịch sử truy cập và hành vi đọc của từng token; dùng chung cho cả hai tab. */
export function useTokenActivity() {
  const [openTokenId, setOpenTokenId] = useState<string | null>(null);
  const [accesses, setAccesses] = useState<Record<string, AccessRow[]>>({});
  const [events, setEvents] = useState<Record<string, ReadingEventRow[]>>({});
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const toggle = useCallback(async (token: TokenSummary) => {
    if (openTokenId === token.id) {
      setOpenTokenId(null);
      return;
    }
    setOpenTokenId(token.id);
    setError(null);
    if (accesses[token.id]) return;
    setLoading(true);
    try {
      const [accessResponse, eventResponse] = await Promise.all([
        apiClient.get<Page<AccessRow>>(`/admin/canary-tokens/${token.id}/accesses`, { params: { page: 0, size: 20 } }),
        apiClient.get<Page<ReadingEventRow>>(`/admin/canary-tokens/${token.id}/events`, { params: { page: 0, size: 50 } }),
      ]);
      setAccesses(current => ({ ...current, [token.id]: accessResponse.data.content }));
      setEvents(current => ({ ...current, [token.id]: eventResponse.data.content }));
    } catch (requestError) {
      setError(actionErrorMessage(requestError, "Không tải được lịch sử truy cập và hành vi đọc."));
    } finally {
      setLoading(false);
    }
  }, [openTokenId, accesses]);

  const close = useCallback(() => setOpenTokenId(null), []);

  /** Xóa bộ nhớ đệm của một token sau khi trạng thái của nó đổi (ví dụ vừa thu hồi). */
  const forget = useCallback((tokenId: string) => {
    const without = <T,>(current: Record<string, T>) =>
      Object.fromEntries(Object.entries(current).filter(([key]) => key !== tokenId));
    setAccesses(without);
    setEvents(without);
  }, []);

  return { openTokenId, accesses, events, loading, error, toggle, close, forget };
}

export type TokenActivity = ReturnType<typeof useTokenActivity>;
