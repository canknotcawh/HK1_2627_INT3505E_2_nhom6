import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Check, ChevronLeft, ChevronRight, LoaderCircle, X } from "lucide-react";
import { Button } from "../components/ui/button";
import { actionErrorMessage, listErrorMessage } from "../lib/http-errors";
import {
  KIND_LABEL,
  listComplaints,
  resolveComplaint,
  STATUS_LABEL,
  type Complaint,
  type ComplaintPage,
  type ComplaintStatus,
} from "../lib/complaints";

const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });
const TABS: Array<{ value: ComplaintStatus | ""; label: string }> = [
  { value: "PENDING", label: "Chờ xử lý" },
  { value: "APPROVED", label: "Đã chấp thuận" },
  { value: "REJECTED", label: "Đã từ chối" },
  { value: "", label: "Tất cả" },
];
const TONE: Record<ComplaintStatus, string> = {
  PENDING: "bg-amber-50 text-amber-800",
  APPROVED: "bg-accent text-accent-foreground",
  REJECTED: "bg-red-50 text-red-700",
};

function ResolvePanel({ complaint, onDone }: { complaint: Complaint; onDone: (updated: Complaint) => void }) {
  const [response, setResponse] = useState("");
  const [reactivate, setReactivate] = useState(complaint.accountSuspended);
  const [working, setWorking] = useState<"APPROVED" | "REJECTED" | null>(null);
  const [error, setError] = useState("");

  const decide = async (decision: "APPROVED" | "REJECTED") => {
    if (!response.trim()) {
      setError("Hãy nhập phản hồi: độc giả sẽ nhận nguyên văn nội dung này qua email.");
      return;
    }
    setWorking(decision);
    setError("");
    try {
      onDone(await resolveComplaint(complaint.id, { decision, response: response.trim(), reactivate: decision === "APPROVED" && reactivate }));
    } catch (e) {
      setError(actionErrorMessage(e, "Không xử lý được khiếu nại này."));
    } finally {
      setWorking(null);
    }
  };

  return (
    <div className="mt-4 grid gap-3 rounded-lg border border-border bg-muted/40 p-4">
      <label className="grid gap-1 text-sm font-medium">
        Phản hồi gửi độc giả
        <textarea rows={3} maxLength={2000} value={response} onChange={(e) => setResponse(e.target.value)}
          placeholder="Nêu lý do chấp thuận hoặc từ chối, và việc độc giả cần làm tiếp theo."
          className="rounded-lg border border-input bg-background px-3 py-2 text-sm font-normal outline-none focus:border-primary focus:ring-2 focus:ring-primary/20" />
      </label>
      {complaint.accountSuspended ? (
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={reactivate} onChange={(e) => setReactivate(e.target.checked)} className="size-4 accent-primary" />
          Mở khóa tài khoản khi chấp thuận
        </label>
      ) : complaint.userId ? (
        <p className="text-sm text-muted-foreground">Tài khoản này không đang bị tạm khóa nên không cần mở khóa.</p>
      ) : (
        <p className="text-sm text-muted-foreground">Email này không khớp tài khoản nào trong hệ thống.</p>
      )}
      {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      <div className="flex flex-wrap gap-2">
        <Button disabled={working !== null} onClick={() => void decide("APPROVED")}>
          {working === "APPROVED" ? <LoaderCircle className="animate-spin" /> : <Check />} Chấp thuận
        </Button>
        <Button variant="outline" disabled={working !== null} onClick={() => void decide("REJECTED")}>
          {working === "REJECTED" ? <LoaderCircle className="animate-spin" /> : <X />} Từ chối
        </Button>
      </div>
    </div>
  );
}

/** Hàng đợi khiếu nại của độc giả bị xử lý rò rỉ: xem giải trình, quyết định và gửi phản hồi. */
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
          Độc giả bị tạm khóa hoặc bị thu hồi token gửi giải trình ở đây. Chấp thuận có thể mở khóa tài khoản; token đã thu hồi không khôi phục lại.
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
        <p role="status" className="text-sm text-muted-foreground">Đang tải khiếu nại…</p>
      ) : rows.length === 0 ? (
        <p className="rounded-xl border border-border bg-card p-8 text-center text-sm text-muted-foreground">
          {status === "PENDING" ? "Không có khiếu nại nào đang chờ xử lý." : "Không có khiếu nại nào."}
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
                  <span className="min-w-0 flex-1 truncate text-sm">{c.fullName} · {c.email}</span>
                  <span className="text-xs text-muted-foreground">{KIND_LABEL[c.kind]} · {dateTime.format(new Date(c.createdAt))}</span>
                </button>
                {open && (
                  <div className="border-t border-border p-4 text-sm">
                    <p className="text-xs font-semibold text-muted-foreground">Giải trình của độc giả</p>
                    <p className="mt-1 whitespace-pre-line">{c.message}</p>
                    {c.userId && (
                      <p className="mt-3">
                        <Link to={`/admin/users/${c.userId}`} className="font-medium text-primary hover:underline">Mở hồ sơ người dùng</Link>
                        {c.accountSuspended && <span className="ml-2 rounded bg-red-50 px-1.5 py-0.5 text-xs font-semibold text-red-700">Đang bị tạm khóa</span>}
                      </p>
                    )}
                    {c.status === "PENDING" ? (
                      <ResolvePanel complaint={c} onDone={replace} />
                    ) : (
                      <div className="mt-4 rounded-lg bg-muted/60 p-3">
                        <p className="text-xs font-semibold text-muted-foreground">
                          Phản hồi bởi {c.resolvedByEmail ?? "quản trị viên"}{c.resolvedAt && ` · ${dateTime.format(new Date(c.resolvedAt))}`}
                          {c.reactivated && " · đã mở khóa tài khoản"}
                        </p>
                        <p className="mt-1 whitespace-pre-line">{c.adminResponse}</p>
                      </div>
                    )}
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
