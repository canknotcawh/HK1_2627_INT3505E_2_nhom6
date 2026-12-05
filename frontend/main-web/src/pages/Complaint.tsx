import { useEffect, useMemo, useState } from "react";
import { CheckCircle2, ImagePlus, LoaderCircle, Send, X } from "lucide-react";
import { useAuth } from "../contexts/AuthContext";
import { LookupForm, MyReports } from "../components/complaints/ReportResults";
import { searchBooks, type BookDto } from "../lib/books";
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
            setImage(null); setBook(null); setSourceUrl(""); setDescription("");
        } catch (e) {
            setError(complaintErrorMessage(e));
        } finally {
            setLoading(false);
        }
    };

    return (
        <div className="container mx-auto grid max-w-6xl gap-3 px-4 py-3">
            <header>
                <h1 className="text-xl font-bold tracking-tight">Báo cáo rò rỉ nội dung sách</h1>
                <p className="mt-0.5 text-sm text-muted-foreground">Thấy sách của thư viện xuất hiện ở nơi không nên có? Chọn lý do, gửi ảnh chụp và theo dõi kết quả ngay tại đây.</p>
            </header>

            {sentCode && (
                <section className="flex flex-wrap items-center gap-x-3 gap-y-1 rounded-xl border border-primary/30 bg-accent px-4 py-3 text-sm" role="status">
                    <CheckCircle2 className="size-4 text-primary" aria-hidden="true" />
                    <span className="font-semibold">Đã gửi báo cáo</span>
                    <span>mã <span className="font-mono font-bold">{sentCode}</span>. Kết quả sẽ được gửi về email{user ? " và hiện trong danh sách" : "; hãy giữ mã để tra cứu"}.</span>
                </section>
            )}

            <div className="grid items-start gap-4 lg:grid-cols-[1.1fr_1fr]">
                <div className="order-2 lg:order-1">
                    {user ? <MyReports refreshKey={sentCode} /> : <LookupForm key={sentCode} initialCode={sentCode} initialEmail={email} />}
                </div>
                <section aria-labelledby="submit-title" className="order-1 rounded-2xl border border-border bg-card p-4 lg:order-2">
                    <h2 id="submit-title" className="mb-3 text-lg font-semibold">Gửi báo cáo mới</h2>
                    <form onSubmit={submit} className="grid gap-3">
                        <div className="grid content-start gap-3">
                            <label className="grid gap-1 text-sm font-medium">Bạn thấy điều gì?
                                <select value={reason} onChange={(e) => setReason(e.target.value as ComplaintReason)} className={field}>
                                    {REASONS.map((item) => <option key={item.value} value={item.value}>{item.title}</option>)}
                                </select>
                                <span className="hidden text-xs font-normal text-muted-foreground xl:block">{REASONS.find((item) => item.value === reason)?.hint}</span>
                            </label>
                            <div className="grid gap-3 sm:grid-cols-2">
                            <label className="grid gap-1 text-sm font-medium">Họ và tên
                                <input required maxLength={255} value={fullName} onChange={(e) => setFullName(e.target.value)} className={field} />
                            </label>
                            <label className="grid gap-1 text-sm font-medium">Email nhận phản hồi
                                <input required type="email" maxLength={255} value={email} onChange={(e) => setEmail(e.target.value)} className={field} />
                            </label>
                        </div>
                        </div>
                        <div className="grid content-start gap-3">
                            <div className="grid gap-1 text-sm font-medium">Cuốn sách liên quan
                            <BookPicker value={book} onChange={setBook} />
                        </div>

                        <div className="grid gap-1 text-sm font-medium"><span>Ảnh bằng chứng <span className="font-normal text-muted-foreground">(PNG, JPG, WebP; tối đa 5 MB)</span></span>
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
                                <label className="flex cursor-pointer items-center justify-center gap-2 rounded-xl border-2 border-dashed border-border p-3 text-center font-normal text-muted-foreground hover:border-primary hover:bg-accent/40">
                                    <ImagePlus className="size-5 text-primary" aria-hidden="true" />
                                    Bấm để chọn ảnh chụp
                                    <input type="file" accept={IMAGE_TYPES.join(",")} className="sr-only" onChange={(e) => pickImage(e.target.files?.[0])} />
                                </label>
                            )}
                        </div>

                        <label className="grid gap-1 text-sm font-medium"><span>Đường dẫn nơi bạn thấy <span className="font-normal text-muted-foreground">(tùy chọn)</span></span>
                            <input type="url" maxLength={500} value={sourceUrl} onChange={(e) => setSourceUrl(e.target.value)} placeholder="https://…" className={field} />
                        </label>
                        <label className="grid gap-1 text-sm font-medium"><span>Ghi chú thêm <span className="font-normal text-muted-foreground">(tùy chọn)</span></span>
                            <textarea rows={2} maxLength={2000} value={description} onChange={(e) => setDescription(e.target.value)} placeholder="Bạn thấy ở đâu, vào lúc nào, trang nào của sách…" className={`${field} h-auto py-2`} />
                        </label>
                        </div>
                        <div className="grid gap-3">
                            {error && <p role="alert" className="text-sm text-red-600">{error}</p>}
                        <button type="submit" disabled={loading} className="inline-flex h-10 w-fit items-center gap-2 rounded-lg bg-primary px-5 text-sm font-semibold text-primary-foreground hover:bg-primary/90 disabled:opacity-50">
                            {loading ? <LoaderCircle className="size-4 animate-spin" /> : <Send className="size-4" />} Gửi báo cáo
                        </button>
                        </div>
                    </form>
                </section>
            </div>
        </div>
    );
}
