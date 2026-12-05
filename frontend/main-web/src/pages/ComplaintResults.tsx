import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { LoaderCircle, Search } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";
import {
    complaintErrorMessage,
    listMyComplaints,
    lookupComplaint,
    markComplaintsSeen,
    REASONS,
    type ComplaintLookup,
    type MyComplaint,
} from "../lib/complaints";
import { StatusCard } from "../components/complaints/StatusCard";

const field =
    "h-10 w-full rounded-lg border border-input bg-background px-3 text-sm outline-none focus:border-primary focus:ring-2 focus:ring-primary/20";
const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });

const REASON_TITLE = Object.fromEntries(REASONS.map((r) => [r.value, r.title])) as Record<string, string>;

/** Báo cáo của chính độc giả: thấy trạng thái và phản hồi của admin ngay trong app; mở ra là đánh dấu đã xem. */
function MyReports() {
    const [items, setItems] = useState<MyComplaint[] | null>(null);

    useEffect(() => {
        let cancelled = false;
        listMyComplaints()
            .then((list) => {
                if (cancelled) return;
                setItems(list);
                if (list.some((c) => c.unread)) void markComplaintsSeen().catch(() => undefined);
            })
            .catch(() => { if (!cancelled) setItems([]); });
        return () => { cancelled = true; };
    }, []);

    if (items === null) return <p className="flex items-center gap-2 text-sm text-muted-foreground"><LoaderCircle className="size-4 animate-spin" /> Đang tải…</p>;
    if (items.length === 0) {
        return (
            <section className="rounded-2xl border border-border bg-card p-5 text-sm text-muted-foreground sm:p-6">
                Bạn chưa gửi báo cáo nào. <Link to="/complaint" className="text-primary hover:underline">Gửi báo cáo rò rỉ</Link>
            </section>
        );
    }
    return <ReportList items={items} />;
}

const STATUS_LABEL = { PENDING: "Đang chờ", CONFIRMED: "Đã xác nhận", DISMISSED: "Chưa đủ cơ sở" } as const;
const STATUS_TONE = {
    PENDING: "bg-amber-50 text-amber-700",
    CONFIRMED: "bg-accent text-primary",
    DISMISSED: "bg-muted text-muted-foreground",
} as const;
const FILTERS = [["ALL", "Tất cả"], ["PENDING", "Đang chờ"], ["CONFIRMED", "Đã xác nhận"], ["DISMISSED", "Chưa đủ cơ sở"]] as const;

/** Danh sách gọn: mỗi báo cáo một dòng, bấm để mở phản hồi chi tiết; lọc theo trạng thái. */
function ReportList({ items }: { items: MyComplaint[] }) {
    const [filter, setFilter] = useState<(typeof FILTERS)[number][0]>("ALL");
    const [open, setOpen] = useState<string | null>(items.find((c) => c.unread)?.code ?? null);
    const shown = filter === "ALL" ? items : items.filter((c) => c.status === filter);
    const count = (key: string) => (key === "ALL" ? items.length : items.filter((c) => c.status === key).length);
    return (
        <section aria-labelledby="mine-title" className="rounded-2xl border border-border bg-card p-5 sm:p-6">
            <div className="flex flex-wrap items-center justify-between gap-3">
                <h2 id="mine-title" className="text-lg font-semibold">Báo cáo của tôi <span className="text-sm font-normal text-muted-foreground">({items.length})</span></h2>
                <div role="tablist" aria-label="Lọc theo trạng thái" className="flex flex-wrap gap-1.5">
                    {FILTERS.map(([key, label]) => (
                        <button key={key} type="button" role="tab" aria-selected={filter === key} onClick={() => setFilter(key)}
                            className={`rounded-full border px-3 py-1 text-xs font-medium ${filter === key ? "border-primary bg-primary text-primary-foreground" : "border-border hover:bg-muted"}`}>
                            {label} {count(key)}
                        </button>
                    ))}
                </div>
            </div>
            {shown.length === 0 ? (
                <p className="mt-4 text-sm text-muted-foreground">Không có báo cáo nào ở trạng thái này.</p>
            ) : (
                <ul className="mt-4 divide-y divide-border overflow-hidden rounded-xl border border-border">
                    {shown.map((c) => {
                        const expanded = open === c.code;
                        return (
                            <li key={c.code} className={c.unread ? "bg-accent/40" : ""}>
                                <button type="button" aria-expanded={expanded} onClick={() => setOpen(expanded ? null : c.code)}
                                    className="flex w-full flex-wrap items-center gap-x-3 gap-y-1 px-4 py-3 text-left hover:bg-muted/50">
                                    <span className="font-mono text-sm font-semibold">{c.code}</span>
                                    <span className={`rounded-full px-2 py-0.5 text-xs font-semibold ${STATUS_TONE[c.status]}`}>{STATUS_LABEL[c.status]}</span>
                                    {c.unread && <span className="rounded-full bg-primary px-2 py-0.5 text-xs font-semibold text-primary-foreground">Mới</span>}
                                    <span className="min-w-0 flex-1 truncate text-sm text-muted-foreground">{REASON_TITLE[c.reason]}{c.bookTitle ? ` · ${c.bookTitle}` : ""}</span>
                                    <span className="text-xs text-muted-foreground">{dateTime.format(new Date(c.createdAt))}</span>
                                </button>
                                {expanded && (
                                    <div className="px-4 pb-4">
                                        <StatusCard result={{ code: c.code, status: c.status, adminResponse: c.adminResponse, createdAt: c.createdAt, resolvedAt: c.resolvedAt }} />
                                    </div>
                                )}
                            </li>
                        );
                    })}
                </ul>
            )}
        </section>
    );
}

function LookupForm({ initialCode, initialEmail }: { initialCode: string; initialEmail: string }) {
    const [code, setCode] = useState(initialCode);
    const [email, setEmail] = useState(initialEmail);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [result, setResult] = useState<ComplaintLookup | null>(null);

    const search = async (event: React.FormEvent) => {
        event.preventDefault();
        setLoading(true);
        setError("");
        setResult(null);
        try {
            setResult(await lookupComplaint(code.trim(), email.trim()));
        } catch (e) {
            setError(complaintErrorMessage(e));
        } finally {
            setLoading(false);
        }
    };

    return (
        <section aria-labelledby="lookup-title" className="rounded-2xl border border-border bg-card p-5 sm:p-6">
            <h2 id="lookup-title" className="text-lg font-semibold">Tra cứu kết quả</h2>
            <p className="mt-1 text-sm text-muted-foreground">Nhập mã báo cáo và email đã dùng khi gửi.</p>
            <form onSubmit={search} className="mt-4 grid gap-3 sm:grid-cols-[1fr_1.4fr_auto] sm:items-end">
                <label className="grid gap-1 text-sm font-medium">Mã báo cáo
                    <input required value={code} onChange={(e) => setCode(e.target.value)} placeholder="KN-XXXXXXXX" className={`${field} font-mono uppercase`} />
                </label>
                <label className="grid gap-1 text-sm font-medium">Email
                    <input required type="email" value={email} onChange={(e) => setEmail(e.target.value)} className={field} />
                </label>
                <button type="submit" disabled={loading} className="inline-flex h-10 items-center justify-center gap-2 rounded-lg border border-primary px-4 text-sm font-semibold text-primary hover:bg-accent disabled:opacity-50">
                    {loading ? <LoaderCircle className="size-4 animate-spin" /> : <Search className="size-4" />} Tra cứu
                </button>
            </form>
            {error && <p role="alert" className="mt-3 text-sm text-red-600">{error}</p>}
            {result && <StatusCard result={result} />}
        </section>
    );
}


export default function ComplaintResults() {
    const { user } = useAuth();
    const [params] = useSearchParams();
    return (
        <div className="container mx-auto grid max-w-3xl gap-6 px-4 py-8">
            <header>
                <h1 className="text-2xl font-bold tracking-tight">Kết quả báo cáo</h1>
                <p className="mt-2 text-sm text-muted-foreground">Xem quản trị viên đã xử lý báo cáo rò rỉ của bạn như thế nào.</p>
            </header>
            {user && <MyReports />}
            <LookupForm initialCode={params.get("code") ?? ""} initialEmail={user?.email ?? ""} />
            <p className="text-sm text-muted-foreground"><Link to="/complaint" className="text-primary hover:underline">Gửi báo cáo mới</Link></p>
        </div>
    );
}
