import { useEffect, useMemo, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { CheckCircle2, Clock, ImagePlus, LoaderCircle, Search, Send, ShieldCheck, X, XCircle } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";
import { searchBooks, type BookDto } from "../lib/books";
import {
    complaintErrorMessage,
    IMAGE_TYPES,
    listMyComplaints,
    lookupComplaint,
    markComplaintsSeen,
    MAX_IMAGE_BYTES,
    REASONS,
    submitComplaint,
    type ComplaintLookup,
    type MyComplaint,
    type ComplaintReason,
} from "../lib/complaints";

const field =
    "h-10 w-full rounded-lg border border-input bg-background px-3 text-sm outline-none focus:border-primary focus:ring-2 focus:ring-primary/20";
const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });

function StatusCard({ result }: { result: ComplaintLookup }) {
    const meta = {
        PENDING: { icon: Clock, tone: "text-amber-700 bg-amber-50", title: "Đang chờ quản trị viên xem xét" },
        CONFIRMED: { icon: ShieldCheck, tone: "text-primary bg-accent", title: "Đã xác nhận và đang xử lý" },
        DISMISSED: { icon: XCircle, tone: "text-muted-foreground bg-muted", title: "Chưa đủ cơ sở để xác nhận rò rỉ" },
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

const REASON_TITLE = Object.fromEntries(REASONS.map((r) => [r.value, r.title])) as Record<string, string>;

/** Báo cáo của chính độc giả: thấy trạng thái và phản hồi của admin ngay trong app; mở ra là đánh dấu đã xem. */
function MyReports({ refreshKey }: { refreshKey: string }) {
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
    }, [refreshKey]);

    if (items === null || items.length === 0) return null;
    return (
        <section aria-labelledby="mine-title" className="rounded-2xl border border-border bg-card p-5 sm:p-6">
            <h2 id="mine-title" className="text-lg font-semibold">Báo cáo của tôi</h2>
            <ul className="mt-4 grid gap-3">
                {items.map((c) => (
                    <li key={c.code} className={`rounded-xl border p-4 ${c.unread ? "border-primary bg-accent/50" : "border-border"}`}>
                        <div className="flex flex-wrap items-center gap-x-3 gap-y-1">
                            <span className="font-mono text-sm font-semibold">{c.code}</span>
                            {c.unread && <span className="rounded-full bg-primary px-2 py-0.5 text-xs font-semibold text-primary-foreground">Kết quả mới</span>}
                            <span className="ml-auto text-xs text-muted-foreground">{dateTime.format(new Date(c.createdAt))}</span>
                        </div>
                        <p className="mt-1 text-sm">{REASON_TITLE[c.reason]}{c.bookTitle ? ` · ${c.bookTitle}` : ""}</p>
                        <StatusCard result={{ code: c.code, status: c.status, adminResponse: c.adminResponse, createdAt: c.createdAt, resolvedAt: c.resolvedAt }} />
                    </li>
                ))}
            </ul>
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

/** Ô chọn sách (không bắt buộc): gõ tên để tìm, bấm kết quả để chọn. */
function BookPicker({ value, onChange }: { value: BookDto | null; onChange: (book: BookDto | null) => void }) {
    const [query, setQuery] = useState("");
    const [results, setResults] = useState<BookDto[]>([]);
    const [open, setOpen] = useState(false);

    useEffect(() => {
        const text = query.trim();
        if (text.length < 2) return;
        let cancelled = false;
        const timer = setTimeout(() => {
            searchBooks({ q: text, size: 6 }).then((page) => { if (!cancelled) setResults(page.content); }).catch(() => { if (!cancelled) setResults([]); });
        }, 250);
        return () => { cancelled = true; clearTimeout(timer); };
    }, [query]);

    if (value) {
        return (
            <div className="flex h-10 items-center justify-between gap-2 rounded-lg border border-input bg-muted/40 px-3 text-sm">
                <span className="truncate font-medium">{value.title}</span>
                <button type="button" onClick={() => onChange(null)} aria-label="Bỏ chọn sách" className="text-muted-foreground hover:text-foreground"><X className="size-4" /></button>
            </div>
        );
    }
    return (
        <div className="relative">
            <input value={query} onChange={(e) => { setQuery(e.target.value); setOpen(true); }} onFocus={() => setOpen(true)} onBlur={() => setTimeout(() => setOpen(false), 150)}
                placeholder="Gõ tên sách để tìm (không bắt buộc)" className={field} />
            {open && query.trim().length >= 2 && results.length > 0 && (
                <ul className="absolute z-20 mt-1 max-h-60 w-full overflow-y-auto rounded-xl border border-border bg-popover p-1 shadow-lg">
                    {results.map((book) => (
                        <li key={book.id}>
                            <button type="button" onMouseDown={(e) => e.preventDefault()} onClick={() => { onChange(book); setQuery(""); setOpen(false); }}
                                className="w-full truncate rounded-lg px-3 py-2 text-left text-sm hover:bg-accent hover:text-accent-foreground">{book.title}</button>
                        </li>
                    ))}
                </ul>
            )}
        </div>
    );
}

/** Báo cáo nội dung sách nghi bị rò rỉ ra ngoài: chọn lý do, đính kèm ảnh, admin truy vết rồi phản hồi. */
export default function Complaint() {
    const { user } = useAuth();
    const [params] = useSearchParams();
    const [email, setEmail] = useState(user?.email ?? "");
    const [fullName, setFullName] = useState(user?.fullName ?? "");
    const [reason, setReason] = useState<ComplaintReason>("FOUND_ONLINE");
    const [book, setBook] = useState<BookDto | null>(null);
    const [sourceUrl, setSourceUrl] = useState("");
    const [description, setDescription] = useState("");
    const [image, setImage] = useState<File | null>(null);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [sentCode, setSentCode] = useState("");

    const preview = useMemo(() => (image ? URL.createObjectURL(image) : ""), [image]);
    useEffect(() => () => { if (preview) URL.revokeObjectURL(preview); }, [preview]);

    const pickImage = (file: File | undefined) => {
        if (!file) return;
        if (!IMAGE_TYPES.includes(file.type)) { setError("Chỉ nhận ảnh PNG, JPG hoặc WebP."); return; }
        if (file.size > MAX_IMAGE_BYTES) { setError("Ảnh quá lớn. Hãy chọn ảnh nhỏ hơn 5 MB."); return; }
        setError("");
        setImage(file);
    };

    const submit = async (event: React.FormEvent) => {
        event.preventDefault();
        if (!image) { setError("Hãy đính kèm ảnh bằng chứng."); return; }
        setLoading(true);
        setError("");
        try {
            setSentCode(await submitComplaint({ email: email.trim(), fullName: fullName.trim(), reason, bookId: book?.id ?? null, sourceUrl, description, image }));
        } catch (e) {
            setError(complaintErrorMessage(e));
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="container mx-auto grid max-w-3xl gap-6 px-4 py-8">
            <header>
                <h1 className="text-2xl font-bold tracking-tight">Báo cáo nội dung sách bị rò rỉ</h1>
                <p className="mt-2 text-sm text-muted-foreground">
                    Thấy nội dung sách của thư viện xuất hiện ở nơi không nên có? Hãy chọn lý do và gửi ảnh chụp. Quản trị viên sẽ truy vết ảnh
                    và phản hồi qua email.
                </p>
            </header>

            {sentCode ? (
                <section className="rounded-2xl border border-primary/30 bg-accent p-5 sm:p-6" role="status">
                    <p className="flex items-center gap-2 font-semibold text-accent-foreground"><CheckCircle2 className="size-5" aria-hidden="true" /> Đã gửi báo cáo</p>
                    <p className="mt-2 text-sm">Mã của bạn: <span className="font-mono text-base font-bold">{sentCode}</span>. Kết quả sẽ hiện ở mục "Báo cáo của tôi" ngay trong trang này (có chấm báo ở menu tài khoản) và được gửi về email. Nếu không đăng nhập, hãy giữ mã này để tra cứu.</p>
                </section>
            ) : (
                <section aria-labelledby="submit-title" className="rounded-2xl border border-border bg-card p-5 sm:p-6">
                    <h2 id="submit-title" className="text-lg font-semibold">Gửi báo cáo</h2>
                    <form onSubmit={submit} className="mt-4 grid gap-5">
                        <fieldset className="grid gap-2">
                            <legend className="mb-1 text-sm font-medium">Bạn thấy điều gì?</legend>
                            {REASONS.map((item) => (
                                <label key={item.value} className={`flex cursor-pointer items-start gap-3 rounded-xl border p-3 text-sm transition-colors ${reason === item.value ? "border-primary bg-accent" : "border-border hover:bg-muted/50"}`}>
                                    <input type="radio" name="reason" value={item.value} checked={reason === item.value} onChange={() => setReason(item.value)} className="mt-0.5 size-4 accent-primary" />
                                    <span><span className="block font-medium">{item.title}</span><span className="text-muted-foreground">{item.hint}</span></span>
                                </label>
                            ))}
                        </fieldset>

                        <div className="grid gap-1 text-sm font-medium">Cuốn sách liên quan
                            <BookPicker value={book} onChange={setBook} />
                        </div>

                        <div className="grid gap-1 text-sm font-medium">Ảnh bằng chứng <span className="font-normal text-muted-foreground">(PNG, JPG hoặc WebP, tối đa 5 MB)</span>
                            {image ? (
                                <div className="flex items-start gap-3 rounded-xl border border-border p-3">
                                    <img src={preview} alt="Ảnh bằng chứng đã chọn" className="max-h-40 rounded-lg border border-border object-contain" />
                                    <div className="min-w-0 flex-1 text-sm font-normal">
                                        <p className="truncate font-medium">{image.name}</p>
                                        <p className="text-muted-foreground">{(image.size / 1024).toFixed(0)} KB</p>
                                    </div>
                                    <button type="button" onClick={() => setImage(null)} aria-label="Bỏ ảnh" className="text-muted-foreground hover:text-foreground"><X className="size-4" /></button>
                                </div>
                            ) : (
                                <label className="flex cursor-pointer flex-col items-center gap-2 rounded-xl border-2 border-dashed border-border p-6 text-center font-normal text-muted-foreground hover:border-primary hover:bg-accent/40">
                                    <ImagePlus className="size-6 text-primary" aria-hidden="true" />
                                    Bấm để chọn ảnh chụp
                                    <input type="file" accept={IMAGE_TYPES.join(",")} className="sr-only" onChange={(e) => pickImage(e.target.files?.[0])} />
                                </label>
                            )}
                        </div>

                        <label className="grid gap-1 text-sm font-medium">Đường dẫn nơi bạn thấy <span className="font-normal text-muted-foreground">(không bắt buộc)</span>
                            <input type="url" maxLength={500} value={sourceUrl} onChange={(e) => setSourceUrl(e.target.value)} placeholder="https://…" className={field} />
                        </label>
                        <label className="grid gap-1 text-sm font-medium">Ghi chú thêm <span className="font-normal text-muted-foreground">(không bắt buộc)</span>
                            <textarea rows={3} maxLength={2000} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Bạn thấy ở đâu, vào lúc nào, trang nào của sách…" className={`${field} h-auto py-2`} />
                        </label>

                        <div className="grid gap-4 sm:grid-cols-2">
                            <label className="grid gap-1 text-sm font-medium">Họ và tên
                                <input required maxLength={255} value={fullName} onChange={(e) => setFullName(e.target.value)} className={field} />
                            </label>
                            <label className="grid gap-1 text-sm font-medium">Email nhận phản hồi
                                <input required type="email" maxLength={255} value={email} onChange={(e) => setEmail(e.target.value)} className={field} />
                            </label>
                        </div>

                        {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
                        <button type="submit" disabled={loading} className="inline-flex h-10 w-fit items-center gap-2 rounded-lg bg-primary px-5 text-sm font-semibold text-primary-foreground hover:bg-primary/90 disabled:opacity-50">
                            {loading ? <LoaderCircle className="size-4 animate-spin" /> : <Send className="size-4" />} Gửi báo cáo
                        </button>
                    </form>
                </section>
            )}

            {user && <MyReports refreshKey={sentCode} />}
            <LookupForm key={sentCode} initialCode={sentCode || params.get("code") || ""} initialEmail={email} />
            <p className="text-sm text-muted-foreground"><Link to="/" className="text-primary hover:underline">Về trang chủ</Link></p>
        </div>
    );
}
