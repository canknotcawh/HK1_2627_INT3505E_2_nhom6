import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { ChevronLeft, ChevronRight, RefreshCw, Search } from "lucide-react";
import { Button } from "../../components/ui/button";
import apiClient from "../../lib/api-client";
import { listErrorMessage } from "../../lib/http-errors";
import { filterParams } from "./api";
import { LogTable } from "./LogTable";
import { inputClass, logPath, noFilters } from "./types";
import type { Filters, LogPage } from "./types";

/** Danh sách phiên đọc thử gần đây kèm bộ lọc và phân trang; tự quản lý trạng thái tải. */
export function RecentSessions() {
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [recent, setRecent] = useState<LogPage>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [draft, setDraft] = useState<Filters>(noFilters);
  const [applied, setApplied] = useState<Filters>(noFilters);

  useEffect(() => {
    const request = new AbortController();
    apiClient.get<LogPage>(logPath, { params: filterParams(page, applied), signal: request.signal })
      .then(({ data }) => {
        if (request.signal.aborted) return;
        if (page > 0 && page >= data.page.totalPages) {
          setPage(Math.max(0, data.page.totalPages - 1));
          return;
        }
        setRecent(data);
        setError("");
        setLoading(false);
      })
      .catch(requestError => {
        if (request.signal.aborted) return;
        setError(listErrorMessage(requestError));
        setLoading(false);
      });
    return () => request.abort();
  }, [page, reload, applied]);

  const refresh = () => {
    setLoading(true);
    setReload(value => value + 1);
  };

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setLoading(true);
    setPage(0);
    setApplied({ ...draft });
  }

  function clearFilters() {
    setLoading(true);
    setPage(0);
    setDraft(noFilters);
    setApplied(noFilters);
  }

  function changePage(next: number) {
    setLoading(true);
    setPage(next);
  }

  return (
    <section className="min-w-0 overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="preview-recent-heading">
      <div className="flex flex-wrap items-center justify-between gap-3 p-4 sm:p-5">
        <div>
          <h2 id="preview-recent-heading" className="font-semibold">Phiên gần đây</h2>
          <p className="mt-1 text-sm text-muted-foreground">Phiên đọc thử trong 30 ngày qua.</p>
        </div>
        <Button type="button" variant="outline" disabled={loading} onClick={refresh}>
          <RefreshCw aria-hidden="true" /> Làm mới
        </Button>
      </div>
      <form className="flex flex-wrap items-end gap-3 border-t border-border px-4 pb-4 pt-4 sm:px-5" onSubmit={applyFilters}>
        <label className="grid min-w-48 flex-1 gap-1 text-sm font-medium">
          Từ khóa
          <input className={inputClass} value={draft.q} placeholder="Mã phiên, sách, người đọc, mã canary"
            onChange={event => setDraft({ ...draft, q: event.target.value })} />
        </label>
        <label className="grid gap-1 text-sm font-medium">
          Từ ngày
          <input type="date" className={inputClass} value={draft.from}
            onChange={event => setDraft({ ...draft, from: event.target.value })} />
        </label>
        <label className="grid gap-1 text-sm font-medium">
          Đến ngày
          <input type="date" className={inputClass} value={draft.to}
            onChange={event => setDraft({ ...draft, to: event.target.value })} />
        </label>
        <label className="grid gap-1 text-sm font-medium">
          Canary
          <select className={inputClass} value={draft.canary}
            onChange={event => setDraft({ ...draft, canary: event.target.value as Filters["canary"] })}>
            <option value="">Tất cả</option>
            <option value="true">Có canary</option>
            <option value="false">Không có canary</option>
          </select>
        </label>
        <Button type="submit" className="h-10 px-3"><Search aria-hidden="true" /> Lọc</Button>
        <Button type="button" variant="outline" className="h-10 px-3" onClick={clearFilters}>Xóa lọc</Button>
      </form>
      {loading ? <p className="p-5 text-sm text-muted-foreground" role="status">Đang tải nhật ký…</p>
        : error ? (
          <div className="flex flex-wrap items-center gap-3 p-5">
            <p className="text-sm text-destructive" role="alert">{error}</p>
            <Button variant="outline" onClick={refresh}>Thử lại</Button>
          </div>
        ) : recent && recent.content.length > 0 ? (
          <>
            <LogTable logs={recent.content} label="Phiên đọc thử gần đây" />
            <nav aria-label="Phân trang nhật ký" className="flex flex-wrap items-center justify-end gap-3 p-4">
              <Button variant="outline" disabled={page === 0} onClick={() => changePage(page - 1)}>
                <ChevronLeft aria-hidden="true" /> Trước
              </Button>
              <span className="text-sm tabular-nums text-muted-foreground">Trang {recent.page.number + 1} / {recent.page.totalPages}</span>
              <Button variant="outline" disabled={page + 1 >= recent.page.totalPages} onClick={() => changePage(page + 1)}>
                Sau <ChevronRight aria-hidden="true" />
              </Button>
            </nav>
          </>
        ) : <p className="border-t border-border p-5 text-sm text-muted-foreground">
          {applied === noFilters ? "Chưa có phiên đọc thử." : "Không có phiên nào khớp bộ lọc."}
        </p>}
    </section>
  );
}
