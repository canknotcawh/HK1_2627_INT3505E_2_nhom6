import { Fragment, useEffect, useId, useState } from "react";
import { ChevronLeft, ChevronRight, RefreshCw } from "lucide-react";
import { Button } from "../../components/ui/button";
import { LeakConsistencyBanner } from "../../components/canary/LeakConsistencyBanner";
import { LeakSuspectTable } from "../../components/canary/LeakSuspectTable";
import { listErrorMessage } from "../../lib/http-errors";
import {
  getLeakInvestigation,
  investigationSaved,
  listLeakInvestigations,
  type LeakInvestigation,
  type LeakInvestigationPage,
} from "../../lib/leak-predictor";
import { dateTime } from "./types";

const dateOnly = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short" });

function formatScore(value: number) {
  return value.toLocaleString("vi-VN", { maximumFractionDigits: 1 });
}

/** Kết quả đã lưu của một lần điều tra: đọc lại từ lịch sử, không gọi Gemini lần nữa. */
function InvestigationDetail({ id }: { id: string }) {
  const tableHeadingId = useId();
  const [investigation, setInvestigation] = useState<LeakInvestigation>();
  const [error, setError] = useState("");

  useEffect(() => {
    const request = new AbortController();
    getLeakInvestigation(id, request.signal)
      .then(data => { if (!request.signal.aborted) setInvestigation(data); })
      .catch(requestError => { if (!request.signal.aborted) setError(listErrorMessage(requestError)); });
    return () => request.abort();
  }, [id]);

  if (error) return <p className="text-sm text-destructive" role="alert">{error}</p>;
  if (!investigation?.result) return <p className="text-sm text-muted-foreground" role="status">Đang tải kết quả đã lưu…</p>;

  const { result } = investigation;
  return (
    <div className="grid gap-3">
      <LeakConsistencyBanner result={result} />
      <div className="text-sm">
        <p>{result.summary}</p>
        <p className="mt-1 text-xs text-muted-foreground">
          Model {result.model} · {result.total_candidates_evaluated} người đọc trong phạm vi ·{" "}
          {dateTime.format(new Date(result.window.from))} → {dateTime.format(new Date(result.window.to))}
        </p>
      </div>
      <div className="overflow-hidden rounded-lg border border-border bg-background">
        <h3 id={tableHeadingId} className="sr-only">Bảng xếp hạng đã lưu</h3>
        {result.ranked_suspects.length === 0
          ? <p className="p-4 text-sm text-muted-foreground">Lần này không có người đọc nào trong phạm vi.</p>
          : <LeakSuspectTable suspects={result.ranked_suspects} bookId={result.window.book_id} labelledBy={tableHeadingId} />}
      </div>
    </div>
  );
}

/** Lịch sử xếp hạng nghi vấn: mỗi lần chạy được backend lưu lại, mới nhất trước. */
export function InvestigationHistory() {
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [history, setHistory] = useState<LeakInvestigationPage>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [openId, setOpenId] = useState<string | null>(null);

  useEffect(() => {
    const request = new AbortController();
    listLeakInvestigations(page, request.signal)
      .then(data => {
        if (request.signal.aborted) return;
        if (page > 0 && page >= data.page.totalPages) {
          setPage(Math.max(0, data.page.totalPages - 1));
          return;
        }
        setHistory(data);
        setError("");
        setLoading(false);
      })
      .catch(requestError => {
        if (request.signal.aborted) return;
        setError(listErrorMessage(requestError));
        setLoading(false);
      });
    return () => request.abort();
  }, [page, reload]);

  // Lần chạy mới nhất nằm ở trang đầu
  useEffect(() => {
    const showNewest = () => {
      setLoading(true);
      setPage(0);
      setReload(value => value + 1);
    };
    investigationSaved.addEventListener("saved", showNewest);
    return () => investigationSaved.removeEventListener("saved", showNewest);
  }, []);

  const refresh = () => {
    setLoading(true);
    setReload(value => value + 1);
  };

  const changePage = (next: number) => {
    setLoading(true);
    setOpenId(null);
    setPage(next);
  };

  return (
    <section className="min-w-0 overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="investigation-history-heading">
      <div className="flex flex-wrap items-center justify-between gap-3 p-4 sm:p-5">
        <div>
          <h2 id="investigation-history-heading" className="font-semibold">Lịch sử xếp hạng nghi vấn</h2>
          <p className="mt-1 text-sm text-muted-foreground">
            Mỗi lần chạy "Xếp hạng nghi vấn" được lưu lại kèm nguyên kết quả, xem lại không tốn lượt gọi AI.
          </p>
        </div>
        <Button type="button" variant="outline" disabled={loading} onClick={refresh}>
          <RefreshCw aria-hidden="true" /> Làm mới
        </Button>
      </div>
      {loading && !history ? <p className="border-t border-border p-5 text-sm text-muted-foreground" role="status">Đang tải lịch sử…</p>
        : error ? (
          <div className="flex flex-wrap items-center gap-3 border-t border-border p-5">
            <p className="text-sm text-destructive" role="alert">{error}</p>
            <Button variant="outline" onClick={refresh}>Thử lại</Button>
          </div>
        ) : history && history.content.length > 0 ? (
          <>
            <div className="overflow-x-auto border-t border-border" tabIndex={0} role="region" aria-labelledby="investigation-history-heading">
              <table className="w-full min-w-[820px] text-left text-sm">
                <thead className="bg-muted/50 text-xs text-muted-foreground">
                  <tr>
                    <th scope="col" className="px-4 py-2.5 font-medium">Thời điểm chạy</th>
                    <th scope="col" className="px-4 py-2.5 font-medium">Sách</th>
                    <th scope="col" className="px-4 py-2.5 font-medium">Cửa sổ dữ liệu</th>
                    <th scope="col" className="px-4 py-2.5 font-medium">Đứng đầu</th>
                    <th scope="col" className="px-4 py-2.5 font-medium">Số người</th>
                    <th scope="col" className="px-4 py-2.5 font-medium">Người chạy</th>
                    <th scope="col" className="px-4 py-2.5 text-right font-medium"><span className="sr-only">Thao tác</span></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-border">
                  {history.content.map(item => {
                    const open = openId === item.id;
                    return (
                      <Fragment key={item.id}>
                        <tr className="align-top">
                          <td className="px-4 py-3 whitespace-nowrap tabular-nums">{dateTime.format(new Date(item.createdAt))}</td>
                          <td className="px-4 py-3">{item.bookTitle ?? "Mọi sách"}</td>
                          <td className="px-4 py-3 whitespace-nowrap tabular-nums text-muted-foreground">
                            {dateOnly.format(new Date(item.windowFrom))} → {dateOnly.format(new Date(item.windowTo))}
                          </td>
                          <td className="px-4 py-3">
                            {item.topSuspectEmail ? (
                              <>
                                <div>{item.topSuspectEmail}</div>
                                <div className="text-xs text-muted-foreground">
                                  {item.topSuspectScore != null && <>Re(w) {formatScore(item.topSuspectScore)}/100</>}
                                  {item.directMatchTokenId && <span className="ml-1.5 rounded bg-red-50 px-1 py-0.5 font-semibold text-red-700">Khớp canary</span>}
                                </div>
                              </>
                            ) : <span className="text-muted-foreground">—</span>}
                          </td>
                          <td className="px-4 py-3 tabular-nums">{item.suspectCount} / {item.candidateCount}</td>
                          <td className="px-4 py-3 text-muted-foreground">{item.adminEmail ?? "—"}</td>
                          <td className="px-4 py-3 text-right">
                            <Button type="button" variant="outline" size="sm" aria-expanded={open}
                              onClick={() => setOpenId(open ? null : item.id)}>
                              {open ? "Ẩn" : "Xem kết quả"}
                            </Button>
                          </td>
                        </tr>
                        {open && (
                          <tr>
                            <td colSpan={7} className="bg-muted/30 px-4 py-4">
                              <InvestigationDetail id={item.id} />
                            </td>
                          </tr>
                        )}
                      </Fragment>
                    );
                  })}
                </tbody>
              </table>
            </div>
            <nav aria-label="Phân trang lịch sử điều tra" className="flex flex-wrap items-center justify-end gap-3 p-4">
              <Button variant="outline" disabled={loading || page === 0} onClick={() => changePage(page - 1)}>
                <ChevronLeft aria-hidden="true" /> Trước
              </Button>
              <span className="text-sm tabular-nums text-muted-foreground">Trang {history.page.number + 1} / {history.page.totalPages}</span>
              <Button variant="outline" disabled={loading || page + 1 >= history.page.totalPages} onClick={() => changePage(page + 1)}>
                Sau <ChevronRight aria-hidden="true" />
              </Button>
            </nav>
          </>
        ) : <p className="border-t border-border p-5 text-sm text-muted-foreground">Chưa có lần xếp hạng nghi vấn nào.</p>}
    </section>
  );
}
