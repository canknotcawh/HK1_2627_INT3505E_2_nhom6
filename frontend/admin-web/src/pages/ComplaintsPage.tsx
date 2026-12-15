import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { ChevronLeft, ChevronRight, LoaderCircle, ScanSearch, ShieldCheck, X } from "lucide-react";
import { Button, buttonVariants } from "../components/ui/button";
import { actionErrorMessage, listErrorMessage } from "../lib/http-errors";
import {
  fetchComplaintImage,
  listComplaints,
  REASON_LABEL,
  resolveComplaint,
  STATUS_LABEL,
  type Complaint,
  type ComplaintPage,
  type ComplaintStatus,
} from "../lib/complaints";

const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });
const TABS: Array<{ value: ComplaintStatus | ""; label: string }> = [
  { value: "PENDING", label: "Chờ xử lý" },
  { value: "CONFIRMED", label: "Đã xác nhận" },
  { value: "DISMISSED", label: "Không đủ cơ sở" },
  { value: "", label: "Tất cả" },
];
const TONE: Record<ComplaintStatus, string> = {
  PENDING: "bg-amber-50 text-amber-800",
  CONFIRMED: "bg-accent text-accent-foreground",
  DISMISSED: "bg-muted text-muted-foreground",
};

function Evidence({ id }: { id: string }) {
  const [url, setUrl] = useState("");
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const request = new AbortController();
    let objectUrl = "";
    fetchComplaintImage(id, request.signal)
      .then((blob) => { objectUrl = URL.createObjectURL(blob); setUrl(objectUrl); })
      .catch(() => { if (!request.signal.aborted) setFailed(true); });
    return () => { request.abort(); if (objectUrl) URL.revokeObjectURL(objectUrl); };
  }, [id]);

  if (failed) return <p className="text-sm text-destructive">Không tải được ảnh bằng chứng.</p>;
  if (!url) return <p className="text-sm text-muted-foreground" role="status">Đang tải ảnh…</p>;
  return (
    <a href={url} target="_blank" rel="noreferrer" title="Mở ảnh gốc">
      <img src={url} alt="Ảnh bằng chứng của độc giả" className="max-h-72 rounded-lg border border-border object-contain" />
    </a>
  );
}

function ResolvePanel({ complaint, onDone }: { complaint: Complaint; onDone: (updated: Complaint) => void }) {
  const [response, setResponse] = useState("");
  const [working, setWorking] = useState<"CONFIRMED" | "DISMISSED" | null>(null);
  const [error, setError] = useState("");

  const decide = async (decision: "CONFIRMED" | "DISMISSED") => {
    if (!response.trim()) {
      setError("Hãy nhập phản hồi: độc giả sẽ nhận nguyên văn nội dung này qua email.");
      return;
    }
    setWorking(decision);
    setError("");
    try {
      onDone(await resolveComplaint(complaint.id, { decision, response: response.trim() }));
    } catch (e) {
      setError(actionErrorMessage(e, "Không xử lý được báo cáo này."));
    } finally {
      setWorking(null);
    }
  };

  return (
    <div className="mt-4 grid gap-3 rounded-lg border border-border bg-muted/40 p-4">
      <label className="grid gap-1 text-sm font-medium">
        Phản hồi gửi độc giả
        <textarea rows={3} maxLength={2000} value={response} onChange={(e) => setResponse(e.target.value)}
          placeholder="Cảm ơn độc giả, nêu kết quả truy vết và việc thư viện đã hoặc sẽ làm."
          className="rounded-lg border border-input bg-background px-3 py-2 text-sm font-normal outline-none focus:border-primary focus:ring-2 focus:ring-primary/20" />
      </label>
      {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      <div className="flex flex-wrap gap-2">
        <Button disabled={working !== null} onClick={() => void decide("CONFIRMED")}>
          {working === "CONFIRMED" ? <LoaderCircle className="animate-spin" /> : <ShieldCheck />} Xác nhận có rò rỉ
        </Button>
        <Button variant="outline" disabled={working !== null} onClick={() => void decide("DISMISSED")}>
          {working === "DISMISSED" ? <LoaderCircle className="animate-spin" /> : <X />} Không đủ cơ sở
        </Button>
      </div>
    </div>
  );
}

/** Hàng đợi báo cáo rò rỉ của độc giả: xem ảnh và lý do, truy vết ảnh, xác nhận hoặc bỏ qua kèm phản hồi. */
export default function ComplaintsPage() {
  const [status, setStatus] = useState<ComplaintStatus | "">("PENDING");
  const [page, setPage] = useState(0);
  const [data, setData] = useState<ComplaintPage>();
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");
  const [openId, setOpenId] = useState<string | null>(null);

  useEffect(() => {
    const request = new AbortController();
    listComplaints(page, status, request.signal)
      .then((result) => { if (!request.signal.aborted) { setData(result); setError(""); } })
      .catch((e) => { if (!request.signal.aborted) setError(listErrorMessage(e)); })
      .finally(() => { if (!request.signal.aborted) setLoading(false); });
    return () => request.abort();
  }, [status, page]);

  const select = (value: ComplaintStatus | "") => {
    if (value === status && page === 0) return;
    setLoading(true);
    setOpenId(null);
    setPage(0);
    setStatus(value);
  };

  const replace = (updated: Complaint) => {
    setData((current) => current && { ...current, content: current.content.map((c) => (c.id === updated.id ? updated : c)) });
    setOpenId(updated.id);
  };

  const rows = data?.content ?? [];
  const totalPages = data?.page.totalPages ?? 0;

  return (
    <div className="mx-auto grid max-w-5xl gap-5">
      <div>
        <h1 className="text-xl font-semibold tracking-tight">Khiếu nại</h1>
        <p className="mt-1 text-sm text-muted-foreground">
          Độc giả báo nội dung sách có vẻ đã bị rò rỉ, kèm ảnh chụp. Truy vết ảnh để biết ảnh thuộc phiên của ai, rồi phản hồi độc giả.
        </p>
      </div>

      <div role="tablist" aria-label="Lọc theo trạng thái" className="flex flex-wrap gap-1 border-b border-border">
        {TABS.map((tab) => (
          <button key={tab.label} type="button" role="tab" aria-selected={status === tab.value} onClick={() => select(tab.value)}
            className={`-mb-px border-b-2 px-4 py-2 text-sm font-medium ${status === tab.value ? "border-primary text-primary" : "border-transparent text-muted-foreground hover:text-foreground"}`}>
            {tab.label}
          </button>
        ))}
      </div>

      {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      {loading ? (
        <p role="status" className="text-sm text-muted-foreground">Đang tải báo cáo…</p>
      ) : rows.length === 0 ? (
        <p className="rounded-xl border border-border bg-card p-8 text-center text-sm text-muted-foreground">
          {status === "PENDING" ? "Không có báo cáo nào đang chờ xử lý." : "Không có báo cáo nào."}
        </p>
      ) : (
        <ul className="grid gap-3">
          {rows.map((c) => {
            const open = openId === c.id;
            return (
              <li key={c.id} className="rounded-xl border border-border bg-card">
                <button type="button" aria-expanded={open} onClick={() => setOpenId(open ? null : c.id)}
                  className="flex w-full flex-wrap items-center gap-x-4 gap-y-1 p-4 text-left">
                  <span className={`rounded-full px-2.5 py-0.5 text-xs font-semibold ${TONE[c.status]}`}>{STATUS_LABEL[c.status]}</span>
                  <span className="font-mono text-sm font-semibold">{c.code}</span>
                  <span className="min-w-0 flex-1 truncate text-sm">{REASON_LABEL[c.reason]}{c.bookTitle ? ` · ${c.bookTitle}` : ""}</span>
                  <span className="text-xs text-muted-foreground">{c.reporterName} · {dateTime.format(new Date(c.createdAt))}</span>
                </button>
                {open && (
                  <div className="grid gap-4 border-t border-border p-4 text-sm md:grid-cols-[minmax(0,1fr)_minmax(0,1.2fr)]">
                    <Evidence id={c.id} />
                    <div className="min-w-0">
                      <dl className="grid gap-2">
                        <div><dt className="text-xs font-semibold text-muted-foreground">Người báo</dt><dd>{c.reporterName} · {c.reporterEmail}{c.reporterUserId && <> · <Link to={`/admin/users/${c.reporterUserId}`} className="font-medium text-primary hover:underline">hồ sơ</Link></>}</dd></div>
                        <div><dt className="text-xs font-semibold text-muted-foreground">Lý do</dt><dd>{REASON_LABEL[c.reason]}</dd></div>
                        {c.bookTitle && <div><dt className="text-xs font-semibold text-muted-foreground">Sách</dt><dd>{c.bookTitle}</dd></div>}
                        {c.sourceUrl && <div><dt className="text-xs font-semibold text-muted-foreground">Nơi thấy</dt><dd className="break-all">{c.sourceUrl}</dd></div>}
                        {c.description && <div><dt className="text-xs font-semibold text-muted-foreground">Ghi chú</dt><dd className="whitespace-pre-line">{c.description}</dd></div>}
                      </dl>
                      <Link to={`/admin/logs?complaintId=${c.id}`} className={`${buttonVariants({ variant: c.status === "PENDING" ? "default" : "outline" })} mt-4 w-fit`}>
                        <ScanSearch aria-hidden="true" /> Truy vết ảnh này
                      </Link>
                      {c.status === "PENDING" ? (
                        <ResolvePanel complaint={c} onDone={replace} />
                      ) : (
                        <div className="mt-4 rounded-lg bg-muted/60 p-3">
                          <p className="text-xs font-semibold text-muted-foreground">
                            Phản hồi bởi {c.resolvedByEmail ?? "quản trị viên"}{c.resolvedAt && ` · ${dateTime.format(new Date(c.resolvedAt))}`}
                          </p>
                          <p className="mt-1 whitespace-pre-line">{c.adminResponse}</p>
                        </div>
                      )}
                    </div>
                  </div>
                )}
              </li>
            );
          })}
        </ul>
      )}

      {totalPages > 1 && (
        <div className="flex items-center justify-end gap-2 text-sm">
          <Button variant="outline" size="sm" disabled={page === 0} onClick={() => { setLoading(true); setPage(page - 1); }}><ChevronLeft /> Trước</Button>
          <span className="tabular-nums text-muted-foreground">Trang {page + 1}/{totalPages}</span>
          <Button variant="outline" size="sm" disabled={page + 1 >= totalPages} onClick={() => { setLoading(true); setPage(page + 1); }}>Sau <ChevronRight /></Button>
        </div>
      )}
    </div>
  );
}
