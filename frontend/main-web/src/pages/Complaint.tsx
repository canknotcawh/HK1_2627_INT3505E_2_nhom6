import { useEffect, useMemo, useRef, useState } from "react";
import { Check, CheckCircle2, Copy, ImagePlus, LoaderCircle, Send, X } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";
import { LookupForm, MyReports } from "../components/complaints/ReportResults";
import { searchBooks, type BookDto } from "../lib/books";
import { useUnreadReports } from "../lib/useUnreadReports";
import {
    complaintErrorMessage,
    IMAGE_TYPES,
    MAX_IMAGE_BYTES,
    REASONS,
    submitComplaint,
    type ComplaintReason,
} from "../lib/complaints";

const field =
    "h-10 w-full rounded-lg border border-input bg-background px-3 text-sm outline-none focus:border-primary focus:ring-2 focus:ring-primary/20";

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
                aria-label="Tìm sách liên quan" placeholder="Gõ tên sách để tìm" className={field} />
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

/** Tiêu đề một bước của form: số thứ tự, tên bước và gợi ý ngắn. */
function Step({ n, title, hint, children }: { n: number; title: string; hint?: string; children: React.ReactNode }) {
    return (
        <fieldset className="grid gap-3 border-0 p-0">
            <legend className="mb-1 flex items-center gap-3">
                <span className="grid size-7 shrink-0 place-items-center rounded-full bg-primary text-sm font-bold text-primary-foreground" aria-hidden="true">{n}</span>
                <span>
                    <span className="block font-semibold">{title}</span>
                    {hint && <span className="block text-xs font-normal text-muted-foreground">{hint}</span>}
                </span>
            </legend>
            <div className="grid gap-3 sm:pl-10">{children}</div>
        </fieldset>
    );
}

/** Màn xác nhận sau khi gửi: hiện mã tra cứu để sao chép. */
function Sent({ code, signedIn, onAgain, onTrack }: { code: string; signedIn: boolean; onAgain: () => void; onTrack: () => void }) {
    const [copied, setCopied] = useState(false);
    const copy = () => {
        void navigator.clipboard?.writeText(code).then(() => { setCopied(true); setTimeout(() => setCopied(false), 1500); }).catch(() => undefined);
    };
    return (
        <section className="rounded-2xl border border-primary/30 bg-card p-6 text-center sm:p-8" role="status">
            <CheckCircle2 className="mx-auto size-10 text-primary" aria-hidden="true" />
            <h2 className="mt-3 text-lg font-semibold">Đã nhận báo cáo của bạn</h2>
            <p className="mt-1 text-sm text-muted-foreground">
                Quản trị viên sẽ truy vết ảnh và phản hồi qua email{signedIn ? ", kết quả cũng hiện ở mục Báo cáo của tôi" : ". Hãy giữ mã dưới đây để tra cứu"}.
            </p>
            <div className="mx-auto mt-5 flex w-fit items-center gap-3 rounded-xl border border-border bg-muted/40 px-4 py-2">
                <span className="font-mono text-lg font-bold tracking-wider">{code}</span>
                <button type="button" onClick={copy} aria-label="Sao chép mã báo cáo" className="text-muted-foreground hover:text-foreground">
                    {copied ? <Check className="size-4 text-primary" /> : <Copy className="size-4" />}
                </button>
            </div>
            <div className="mt-6 flex flex-wrap justify-center gap-3">
                <button type="button" onClick={onTrack} className="h-10 rounded-lg bg-primary px-5 text-sm font-semibold text-primary-foreground hover:bg-primary/90">
                    {signedIn ? "Xem báo cáo của tôi" : "Tra cứu kết quả"}
                </button>
                <button type="button" onClick={onAgain} className="h-10 rounded-lg border border-border px-5 text-sm font-semibold hover:bg-muted">Gửi báo cáo khác</button>
            </div>
        </section>
    );
}

type Tab = "send" | "track";

/** Báo cáo nội dung sách nghi bị rò rỉ ra ngoài: chọn lý do, đính kèm ảnh, admin truy vết rồi phản hồi. */
export default function Complaint() {
    const { user } = useAuth();
    const unread = useUnreadReports(!!user);
    const [tab, setTab] = useState<Tab>("send");
    const [email, setEmail] = useState(user?.email ?? "");
    const [fullName, setFullName] = useState(user?.fullName ?? "");
    const [reason, setReason] = useState<ComplaintReason>("FOUND_ONLINE");
    const [book, setBook] = useState<BookDto | null>(null);
    const [sourceUrl, setSourceUrl] = useState("");
    const [description, setDescription] = useState("");
    const [image, setImage] = useState<File | null>(null);
    const [dragging, setDragging] = useState(false);
    const [loading, setLoading] = useState(false);
    const [error, setError] = useState("");
    const [sentCode, setSentCode] = useState("");
    const fileInput = useRef<HTMLInputElement>(null);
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
            setImage(null); setBook(null); setSourceUrl(""); setDescription("");
        } catch (e) {
            setError(complaintErrorMessage(e));
        } finally {
            setLoading(false);
        }
    };

    const tabClass = (active: boolean) =>
        `relative -mb-px border-b-2 px-4 py-2.5 text-sm font-semibold transition-colors ${active ? "border-primary text-primary" : "border-transparent text-muted-foreground hover:text-foreground"}`;

    return (
        <div className="mx-auto grid w-full max-w-3xl gap-5">
            <header>
                <h1 className="text-2xl font-bold tracking-tight">Báo cáo rò rỉ nội dung sách</h1>
                <p className="mt-1 text-sm text-muted-foreground">
                    Thấy sách của thư viện xuất hiện ở nơi không nên có? Gửi ảnh chụp, chúng tôi truy vết nguồn rò và phản hồi cho bạn.
                </p>
            </header>

            <div role="tablist" aria-label="Báo cáo rò rỉ" className="flex border-b border-border">
                <button type="button" role="tab" aria-selected={tab === "send"} onClick={() => setTab("send")} className={tabClass(tab === "send")}>Gửi báo cáo</button>
                <button type="button" role="tab" aria-selected={tab === "track"} onClick={() => setTab("track")} className={tabClass(tab === "track")}>
                    {user ? "Báo cáo của tôi" : "Tra cứu kết quả"}
                    {unread > 0 && <span className="ml-2 rounded-full bg-primary px-1.5 py-0.5 text-xs text-primary-foreground">{unread}</span>}
                </button>
            </div>

            {tab === "track" ? (
                user ? <MyReports refreshKey={sentCode} /> : <LookupForm key={sentCode} initialCode={sentCode} initialEmail={email} />
            ) : sentCode ? (
                <Sent code={sentCode} signedIn={!!user} onAgain={() => setSentCode("")} onTrack={() => setTab("track")} />
            ) : (
                <form onSubmit={submit} className="grid gap-7 rounded-2xl border border-border bg-card p-5 sm:p-7">
                    <Step n={1} title="Bạn thấy điều gì?">
                        <div role="radiogroup" aria-label="Lý do báo cáo" className="grid gap-2">
                            {REASONS.map((item) => (
                                <label key={item.value}
                                    className={`flex cursor-pointer items-start gap-3 rounded-xl border p-3 transition-colors ${reason === item.value ? "border-primary bg-accent/50" : "border-border hover:bg-muted/50"}`}>
                                    <input type="radio" name="reason" value={item.value} checked={reason === item.value} onChange={() => setReason(item.value)} className="mt-1 accent-[var(--color-primary)]" />
                                    <span className="text-sm">
                                        <span className="block font-medium">{item.title}</span>
                                        <span className="block text-xs text-muted-foreground">{item.hint}</span>
                                    </span>
                                </label>
                            ))}
                        </div>
                        {reason === "OTHER" && (
                            <label className="grid gap-1 text-sm font-medium">Mô tả lý do của bạn
                                <textarea required autoFocus rows={3} maxLength={2000} value={description} onChange={(e) => setDescription(e.target.value)}
                                    placeholder="Bạn thấy điều gì bất thường? Ở đâu, vào lúc nào…" className={`${field} h-auto py-2`} />
                            </label>
                        )}
                    </Step>

                    <Step n={2} title="Ảnh bằng chứng" hint="PNG, JPG hoặc WebP, tối đa 5 MB. Ảnh càng nguyên vẹn, càng dễ truy vết.">
                        {image ? (
                            <div className="flex items-start gap-3 rounded-xl border border-border p-3">
                                <img src={preview} alt="Ảnh bằng chứng đã chọn" className="max-h-40 rounded-lg border border-border object-contain" />
                                <div className="min-w-0 flex-1 text-sm">
                                    <p className="truncate font-medium">{image.name}</p>
                                    <p className="text-muted-foreground">{(image.size / 1024).toFixed(0)} KB</p>
                                </div>
                                <button type="button" onClick={() => setImage(null)} aria-label="Bỏ ảnh" className="text-muted-foreground hover:text-foreground"><X className="size-4" /></button>
                            </div>
                        ) : (
                            <label
                                onDragOver={(e) => { e.preventDefault(); setDragging(true); }}
                                onDragLeave={() => setDragging(false)}
                                onDrop={(e) => { e.preventDefault(); setDragging(false); pickImage(e.dataTransfer.files?.[0]); }}
                                className={`flex cursor-pointer flex-col items-center justify-center gap-1 rounded-xl border-2 border-dashed p-8 text-center text-sm transition-colors ${dragging ? "border-primary bg-accent/60" : "border-border hover:border-primary hover:bg-accent/40"}`}>
                                <ImagePlus className="size-7 text-primary" aria-hidden="true" />
                                <span className="font-medium">Kéo thả ảnh vào đây hoặc bấm để chọn</span>
                                <input ref={fileInput} type="file" accept={IMAGE_TYPES.join(",")} aria-label="Chọn ảnh bằng chứng" className="sr-only" onChange={(e) => pickImage(e.target.files?.[0])} />
                            </label>
                        )}
                    </Step>

                    <Step n={3} title="Thông tin thêm" hint="Không bắt buộc, nhưng giúp xác minh nhanh hơn.">
                        <div className="grid gap-1 text-sm font-medium">Cuốn sách liên quan
                            <BookPicker value={book} onChange={setBook} />
                        </div>
                        <label className="grid gap-1 text-sm font-medium">Đường dẫn nơi bạn thấy
                            <input type="url" maxLength={500} value={sourceUrl} onChange={(e) => setSourceUrl(e.target.value)} placeholder="https://…" className={field} />
                        </label>
                        {reason !== "OTHER" && (
                            <label className="grid gap-1 text-sm font-medium">Ghi chú
                                <textarea rows={3} maxLength={2000} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Bạn thấy ở đâu, vào lúc nào, trang nào của sách…" className={`${field} h-auto py-2`} />
                            </label>
                        )}
                    </Step>

                    <Step n={4} title="Người gửi" hint="Kết quả xử lý được gửi về email này.">
                        <div className="grid gap-3 sm:grid-cols-2">
                            <label className="grid gap-1 text-sm font-medium">Họ và tên
                                <input required maxLength={255} value={fullName} onChange={(e) => setFullName(e.target.value)} className={field} />
                            </label>
                            <label className="grid gap-1 text-sm font-medium">Email
                                <input required type="email" maxLength={255} value={email} onChange={(e) => setEmail(e.target.value)} className={field} />
                            </label>
                        </div>
                    </Step>

                    {error && <p role="alert" className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{error}</p>}
                    <button type="submit" disabled={loading} className="inline-flex h-11 w-full items-center justify-center gap-2 rounded-lg bg-primary text-sm font-semibold text-primary-foreground hover:bg-primary/90 disabled:opacity-50">
                        {loading ? <LoaderCircle className="size-4 animate-spin" /> : <Send className="size-4" />} Gửi báo cáo
                    </button>
                </form>
            )}
        </div>
    );
}
