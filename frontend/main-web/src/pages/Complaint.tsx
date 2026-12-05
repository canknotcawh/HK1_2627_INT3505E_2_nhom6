import { useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { CheckCircle2, Clock, LoaderCircle, Search, Send, XCircle } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";
import {
    complaintErrorMessage,
    KIND_LABEL,
    lookupComplaint,
    submitComplaint,
    type ComplaintKind,
    type ComplaintLookup,
} from "../lib/complaints";

const field =
    "h-10 w-full rounded-lg border border-input bg-background px-3 text-sm outline-none focus:border-primary focus:ring-2 focus:ring-primary/20";
const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });

function StatusCard({ result }: { result: ComplaintLookup }) {
    const meta = {
        PENDING: { icon: Clock, tone: "text-amber-700 bg-amber-50", title: "Đang chờ quản trị viên xem xét" },
        APPROVED: { icon: CheckCircle2, tone: "text-primary bg-accent", title: "Khiếu nại được chấp thuận" },
        REJECTED: { icon: XCircle, tone: "text-red-700 bg-red-50", title: "Khiếu nại bị từ chối" },
    }[result.status];
    const Icon = meta.icon;
    return (
        <div className="mt-4 rounded-xl border border-border p-4" role="status">
            <p className={`inline-flex items-center gap-2 rounded-lg px-3 py-1.5 text-sm font-semibold ${meta.tone}`}>
                <Icon className="size-4" aria-hidden="true" /> {meta.title}
            </p>
            <p className="mt-3 text-sm text-muted-foreground">
                Mã <span className="font-mono font-semibold text-foreground">{result.code}</span> · gửi lúc{" "}
                {dateTime.format(new Date(result.createdAt))}
                {result.resolvedAt && <> · xử lý lúc {dateTime.format(new Date(result.resolvedAt))}</>}
            </p>
            {result.adminResponse && (
                <div className="mt-3 rounded-lg bg-muted p-3 text-sm">
                    <p className="text-xs font-semibold text-muted-foreground">Phản hồi của quản trị viên</p>
                    <p className="mt-1 whitespace-pre-line">{result.adminResponse}</p>
                </div>
            )}
        </div>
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
            <p className="mt-1 text-sm text-muted-foreground">Nhập mã khiếu nại và email đã dùng khi gửi.</p>
            <form onSubmit={search} className="mt-4 grid gap-3 sm:grid-cols-[1fr_1.4fr_auto] sm:items-end">
                <label className="grid gap-1 text-sm font-medium">Mã khiếu nại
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

/** Khiếu nại việc bị xử lý rò rỉ. Công khai vì người bị tạm khóa không đăng nhập được. */
export default function Complaint() {
    const { user } = useAuth();
    const [params] = useSearchParams();
    const [email, setEmail] = useState(user?.email ?? "");
    const [fullName, setFullName] = useState(user?.fullName ?? "");
    const [kind, setKind] = useState<ComplaintKind>("SUSPENDED");
    const [message, setMessage] = useState("");
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [sentCode, setSentCode] = useState("");

    const submit = async (event: React.FormEvent) => {
        event.preventDefault();
        setLoading(true);
        setError("");
        try {
            setSentCode(await submitComplaint({ email: email.trim(), fullName: fullName.trim(), kind, message: message.trim() }));
        } catch (e) {
            setError(complaintErrorMessage(e));
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="container mx-auto grid max-w-3xl gap-6 px-4 py-8">
            <header>
                <h1 className="text-2xl font-bold tracking-tight">Khiếu nại xử lý rò rỉ</h1>
                <p className="mt-2 text-sm text-muted-foreground">
                    Nếu bạn cho rằng tài khoản bị tạm khóa hoặc liên kết đọc sách bị thu hồi là nhầm lẫn, hãy gửi khiếu nại.
                    Quản trị viên sẽ xem lại bằng chứng và trả lời qua email.
                </p>
            </header>

            {sentCode ? (
                <section className="rounded-2xl border border-primary/30 bg-accent p-5 sm:p-6" role="status">
                    <p className="flex items-center gap-2 font-semibold text-accent-foreground"><CheckCircle2 className="size-5" aria-hidden="true" /> Đã gửi khiếu nại</p>
                    <p className="mt-2 text-sm">Mã của bạn: <span className="font-mono text-base font-bold">{sentCode}</span>. Hãy giữ mã này để tra cứu kết quả; chúng tôi cũng gửi kết quả về email khi xử lý xong.</p>
                </section>
            ) : (
                <section aria-labelledby="submit-title" className="rounded-2xl border border-border bg-card p-5 sm:p-6">
                    <h2 id="submit-title" className="text-lg font-semibold">Gửi khiếu nại</h2>
                    <form onSubmit={submit} className="mt-4 grid gap-4">
                        <div className="grid gap-4 sm:grid-cols-2">
                            <label className="grid gap-1 text-sm font-medium">Họ và tên
                                <input required maxLength={255} value={fullName} onChange={(e) => setFullName(e.target.value)} className={field} />
                            </label>
                            <label className="grid gap-1 text-sm font-medium">Email của tài khoản
                                <input required type="email" maxLength={255} value={email} onChange={(e) => setEmail(e.target.value)} className={field} />
                            </label>
                        </div>
                        <label className="grid gap-1 text-sm font-medium">Bạn khiếu nại về việc gì?
                            <select value={kind} onChange={(e) => setKind(e.target.value as ComplaintKind)} className={field}>
                                {(Object.keys(KIND_LABEL) as ComplaintKind[]).map((k) => <option key={k} value={k}>{KIND_LABEL[k]}</option>)}
                            </select>
                        </label>
                        <label className="grid gap-1 text-sm font-medium">Giải trình
                            <textarea required minLength={20} maxLength={2000} rows={5} value={message} onChange={(e) => setMessage(e.target.value)}
                                placeholder="Mô tả vì sao bạn cho rằng đây là nhầm lẫn (ít nhất 20 ký tự): bạn đã đọc sách lúc nào, dùng thiết bị nào, có ai khác dùng chung tài khoản không…"
                                className={`${field} h-auto py-2`} />
                            <span className="text-xs font-normal text-muted-foreground">{message.trim().length}/2000 ký tự</span>
                        </label>
                        {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
                        <button type="submit" disabled={loading} className="inline-flex h-10 w-fit items-center gap-2 rounded-lg bg-primary px-5 text-sm font-semibold text-primary-foreground hover:bg-primary/90 disabled:opacity-50">
                            {loading ? <LoaderCircle className="size-4 animate-spin" /> : <Send className="size-4" />} Gửi khiếu nại
                        </button>
                    </form>
                </section>
            )}

            <LookupForm key={sentCode} initialCode={sentCode || params.get("code") || ""} initialEmail={email} />
            <p className="text-sm text-muted-foreground"><Link to="/login" className="text-primary hover:underline">Quay lại đăng nhập</Link></p>
        </div>
    );
}
