import { Fragment, useCallback, useEffect, useState } from "react";
import { AlertTriangle, ChevronDown, ChevronRight, LoaderCircle, Search } from "lucide-react";
import apiClient from "../../lib/api-client";
import type { Page } from "../../lib/page";
import { actionErrorMessage, listErrorMessage } from "../../lib/http-errors";
import { TokenTable } from "./TokenTable";
import { PAGE_SIZE, formatDateTime, groupKey } from "./shared";
import type { GroupSummary, TokenSummary } from "./shared";
import type { TokenActivity } from "./useTokenActivity";

/** Tab "Người đọc × PDF": mỗi dòng gom mọi token của một người đọc cho một cuốn sách. */
export function GroupsTab({ bookId, initialQuery = "", activity, busyId, onRevoke }: {
  bookId: string;
  /** Từ khóa lọc sẵn khi mở từ liên kết `?q=` (ví dụ email từ bảng điều tra leak) */
  initialQuery?: string;
  activity: TokenActivity;
  busyId: string | null;
  onRevoke: (token: TokenSummary) => Promise<boolean>;
}) {
  const [groups, setGroups] = useState<GroupSummary[]>([]);
  const [page, setPage] = useState(0);
  const [totalPages, setTotalPages] = useState(0);
  const [totalElements, setTotalElements] = useState(0);
  const [query, setQuery] = useState(initialQuery);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  const [expanded, setExpanded] = useState<string | null>(null);
  const [tokens, setTokens] = useState<Record<string, TokenSummary[]>>({});
  const [tokensLoading, setTokensLoading] = useState(false);
  const [tokensError, setTokensError] = useState<string | null>(null);

  const { close: closeActivity } = activity;

  const [reload, setReload] = useState(0);

  // Thao tác của người dùng (đổi trang, lọc, làm mới) tự bật loading trước; effect chỉ nạp dữ liệu.
  useEffect(() => {
    const request = new AbortController();
    apiClient.get<Page<GroupSummary>>("/admin/canary-tokens/groups", {
      params: { page, size: PAGE_SIZE, ...(bookId ? { bookId } : {}), ...(query.trim() ? { q: query.trim() } : {}) },
      signal: request.signal,
    }).then(response => {
      setGroups(response.data.content);
      setTotalPages(response.data.totalPages);
      setTotalElements(response.data.totalElements);
      setError(null);
      setExpanded(null);
      closeActivity();
    }).catch(requestError => {
      if (!request.signal.aborted) setError(listErrorMessage(requestError));
    }).finally(() => {
      if (!request.signal.aborted) setLoading(false);
    });
    return () => request.abort();
  }, [bookId, page, query, reload, closeActivity]);

  const loadTokens = useCallback(async (group: GroupSummary) => {
    setTokensLoading(true);
    setTokensError(null);
    try {
      const response = await apiClient.get<Page<TokenSummary>>("/admin/canary-tokens", {
        params: { bookId: group.book.id, userId: group.user.id, page: 0, size: 50 },
      });
      setTokens(current => ({ ...current, [groupKey(group)]: response.data.content }));
    } catch (requestError) {
      setTokensError(actionErrorMessage(requestError, "Không tải được token của nhóm này."));
    } finally {
      setTokensLoading(false);
    }
  }, []);

  const toggle = async (group: GroupSummary) => {
    const key = groupKey(group);
    closeActivity();
    if (expanded === key) {
      setExpanded(null);
      return;
    }
    setExpanded(key);
    setTokens(current => Object.fromEntries(Object.entries(current).filter(([k]) => k !== key)));
    await loadTokens(group);
  };

  const refresh = async (group: GroupSummary) => {
    await loadTokens(group);
    setLoading(true);
    setReload(value => value + 1);
  };

  const revoke = async (group: GroupSummary, token: TokenSummary) => {
    if (await onRevoke(token)) await refresh(group);
  };

  return (
    <>
      <div className="flex flex-wrap items-center gap-3 rounded-xl border border-gray-100 bg-white p-4">
        <label className="relative min-w-64 flex-1">
          <Search className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-neutral-400" />
          <input value={query} onChange={event => { setLoading(true); setPage(0); setQuery(event.target.value); }}
            placeholder="Tìm theo email người đọc, họ tên, tên sách hoặc mã token"
            className="h-10 w-full rounded-lg border border-gray-200 bg-white pl-9 pr-3 text-sm outline-none focus:border-[#e60023] focus:ring-2 focus:ring-[#e60023]/15" />
        </label>
        <span className="rounded-full bg-red-50 px-3 py-1 text-sm font-medium text-[#c7001e]">{totalElements} nhóm</span>
      </div>

      {error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      <div className="overflow-hidden rounded-xl border border-gray-100 bg-white">
        <table className="w-full table-fixed text-left text-sm">
          <colgroup>
            <col className="w-[26%]" /><col className="w-[22%]" /><col className="w-[12%]" />
            <col className="w-[9%]" /><col className="w-[8%]" /><col className="w-[15%]" /><col className="w-[8%]" />
          </colgroup>
          <thead className="bg-neutral-50 text-sm uppercase tracking-wide text-neutral-500">
            <tr>
              <th className="px-3 py-3 font-medium">Người đọc</th>
              <th className="px-3 py-3 font-medium">Sách</th>
              <th className="px-3 py-3 font-medium">Token</th>
              <th className="px-3 py-3 font-medium">Lượt đọc</th>
              <th className="px-3 py-3 font-medium">IP</th>
              <th className="px-3 py-3 font-medium">Lần cuối</th>
              <th className="px-3 py-3 text-right font-medium" />
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-100">
            {loading ? (
              <tr><td colSpan={7} className="px-3 py-10 text-center text-neutral-500"><LoaderCircle className="mr-2 inline size-4 animate-spin" />Đang tải…</td></tr>
            ) : groups.length === 0 ? (
              <tr><td colSpan={7} className="px-3 py-10 text-center text-neutral-500">Không có lượt cấp token nào khớp.</td></tr>
            ) : groups.map(group => {
              const key = groupKey(group);
              const isOpen = expanded === key;
              return (
                <Fragment key={key}>
                  <tr className="cursor-pointer hover:bg-neutral-50/70" onClick={() => void toggle(group)}>
                    <td className="px-3 py-3">
                      <span className="block truncate text-gray-800">{group.user.email}</span>
                      <span className="block truncate text-sm text-neutral-500">{group.user.fullName}</span>
                    </td>
                    <td className="px-3 py-3 text-gray-700"><span className="line-clamp-2">{group.book.title}</span></td>
                    <td className="px-3 py-3 text-sm text-neutral-600">
                      {group.tokenCount}
                      <span className="ml-1 text-neutral-400">({group.activeTokenCount} còn hạn)</span>
                    </td>
                    <td className="px-3 py-3 text-sm text-neutral-600">{group.accessCount}</td>
                    <td className="px-3 py-3 text-sm text-neutral-600">
                      {group.distinctIpCount}
                      {group.distinctIpCount > 1 && <AlertTriangle className="ml-1 inline size-3.5 text-amber-600" aria-label="Nhiều IP" />}
                    </td>
                    <td className="px-3 py-3 text-sm text-neutral-600">{formatDateTime(group.lastSeenAt)}</td>
                    <td className="px-3 py-3 text-right text-neutral-400">
                      {isOpen ? <ChevronDown className="inline size-4" /> : <ChevronRight className="inline size-4" />}
                    </td>
                  </tr>
                  {isOpen && (
                    <tr className="bg-neutral-50/70">
                      <td colSpan={7} className="px-4 py-3">
                        <div className="rounded-lg border border-gray-200 bg-white p-3">
                          <div className="mb-2 flex flex-wrap items-center justify-between gap-2 text-sm font-semibold uppercase tracking-wide text-neutral-500">
                            <span>{group.tokenCount} token đã cấp cho {group.user.email} · {group.book.title}</span>
                            <button type="button" onClick={() => void refresh(group)}
                              className="rounded-md border border-gray-200 px-2 py-1 text-xs font-medium normal-case text-gray-600 hover:bg-neutral-50">
                              Làm mới
                            </button>
                          </div>
                          {tokensError && <p role="alert" className="mb-2 rounded-md bg-red-50 p-2 text-sm text-red-800">{tokensError}</p>}
                          {tokensLoading && !tokens[key] ? (
                            <p className="py-4 text-center text-sm text-neutral-500"><LoaderCircle className="mr-1 inline size-3.5 animate-spin" />Đang tải…</p>
                          ) : (tokens[key] ?? []).length === 0 ? (
                            <p className="py-4 text-center text-sm text-neutral-500">Nhóm này không còn token nào.</p>
                          ) : (
                            <TokenTable tokens={tokens[key]} activity={activity} busyId={busyId}
                              onRevoke={token => void revoke(group, token)} />
                          )}
                        </div>
                      </td>
                    </tr>
                  )}
                </Fragment>
              );
            })}
          </tbody>
        </table>
        <div className="flex items-center justify-between border-t border-gray-100 px-4 py-3 text-sm text-neutral-500">
          <span>Trang {totalPages === 0 ? 0 : page + 1} / {totalPages}</span>
          <div className="flex gap-2">
            <button type="button" disabled={page <= 0 || loading} onClick={() => { setLoading(true); setPage(value => Math.max(0, value - 1)); }}
              className="rounded-md border border-gray-200 px-3 py-1 disabled:opacity-40">Trước</button>
            <button type="button" disabled={page + 1 >= totalPages || loading} onClick={() => { setLoading(true); setPage(value => value + 1); }}
              className="rounded-md border border-gray-200 px-3 py-1 disabled:opacity-40">Sau</button>
          </div>
        </div>
      </div>
    </>
  );
}
