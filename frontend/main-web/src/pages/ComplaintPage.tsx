import { useCallback, useEffect, useRef, useState } from "react";
import {
    AlertTriangle,
    CheckCircle2,
    ChevronLeft,
    ChevronRight,
    Clock,
    ImagePlus,
    LoaderCircle,
    PlusCircle,
    Send,
    ShieldAlert,
    X,
} from "lucide-react";
import { Link } from "react-router-dom";
import apiClient from "@/lib/api-client";
import { Button } from "@/components/ui/button";

// ─── Types ───────────────────────────────────────────────────────────────────

type ComplaintStatus = "PENDING" | "IN_PROGRESS" | "RESOLVED" | "REJECTED";

type AttachmentInfo = {
    id: string;
    originalName: string;
    contentType: string;
    fileSize: number;
    createdAt: string;
};

type Complaint = {
    id: string;
    subject: string;
    description: string;
    status: ComplaintStatus;
    adminNote: string | null;
    createdAt: string;
    updatedAt: string;
    attachments: AttachmentInfo[];
};

type Page<T> = {
    content: T[];
    totalPages: number;
    totalElements: number;
    number: number;
};

// ─── Helpers ─────────────────────────────────────────────────────────────────

const MAX_FILES = 5;
const MAX_FILE_SIZE_MB = 10;
const ALLOWED_TYPES = ["image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp"];

function statusLabel(status: ComplaintStatus) {
    const map: Record<ComplaintStatus, { label: string; cls: string }> = {
        PENDING: { label: "Chờ xử lý", cls: "bg-amber-50 text-amber-700 border-amber-200" },
        IN_PROGRESS: { label: "Đang xử lý", cls: "bg-blue-50 text-blue-700 border-blue-200" },
        RESOLVED: { label: "Đã giải quyết", cls: "bg-emerald-50 text-emerald-700 border-emerald-200" },
        REJECTED: { label: "Bị từ chối", cls: "bg-red-50 text-red-700 border-red-200" },
    };
    const s = map[status] ?? map.PENDING;
    return (
        <span className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium ${s.cls}`}>
            {s.label}
        </span>
    );
}

function fmtDate(iso: string) {
    return new Date(iso).toLocaleString("vi-VN", {
        day: "2-digit", month: "2-digit", year: "numeric",
        hour: "2-digit", minute: "2-digit",
    });
}

function fmtSize(bytes: number) {
    if (bytes < 1024) return `${bytes} B`;
    if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`;
    return `${(bytes / (1024 * 1024)).toFixed(1)} MB`;
}

// ─── Sub-components ───────────────────────────────────────────────────────────

function ImagePreviewModal({ src, onClose }: { src: string; onClose: () => void }) {
    return (
        <div
            className="fixed inset-0 z-50 flex items-center justify-center bg-black/70 p-4"
            onClick={onClose}
        >
            <button
                className="absolute right-4 top-4 rounded-full bg-white/10 p-2 text-white hover:bg-white/20"
                onClick={onClose}
                aria-label="Đóng"
            >
                <X className="h-5 w-5" />
            </button>
            <img
                src={src}
                alt="Ảnh đính kèm"
                className="max-h-[85vh] max-w-full rounded-xl shadow-2xl"
                onClick={(e) => e.stopPropagation()}
            />
        </div>
    );
}

function ComplaintCard({ complaint }: { complaint: Complaint }) {
    const [previewUrl, setPreviewUrl] = useState<string | null>(null);
    const [loadingId, setLoadingId] = useState<string | null>(null);

    const openImage = async (att: AttachmentInfo) => {
        setLoadingId(att.id);
        try {
            const resp = await apiClient.get(`/api/v1/complaints/attachments/${att.id}`, {
                responseType: "blob",
            });
            const url = URL.createObjectURL(resp.data as Blob);
            setPreviewUrl(url);
        } catch {
            /* ignore */
        } finally {
            setLoadingId(null);
        }
    };

    return (
        <div className="rounded-2xl border border-gray-100 bg-white p-5 shadow-sm">
            <div className="flex flex-wrap items-start justify-between gap-2">
                <div>
                    <p className="font-semibold text-gray-900">{complaint.subject}</p>
                    <p className="mt-0.5 text-xs text-gray-400">{fmtDate(complaint.createdAt)}</p>
                </div>
                {statusLabel(complaint.status)}
            </div>

            <p className="mt-3 whitespace-pre-wrap text-sm text-gray-700">{complaint.description}</p>

            {complaint.adminNote && (
                <div className="mt-3 rounded-xl border border-blue-100 bg-blue-50 px-4 py-3 text-sm text-blue-800">
                    <span className="font-semibold">Phản hồi từ Admin: </span>
                    {complaint.adminNote}
                </div>
            )}

            {complaint.attachments.length > 0 && (
                <div className="mt-3">
                    <p className="mb-1.5 text-xs font-medium text-gray-500">
                        Ảnh đính kèm ({complaint.attachments.length})
                    </p>
                    <div className="flex flex-wrap gap-2">
                        {complaint.attachments.map((att) => (
                            <button
                                key={att.id}
                                onClick={() => void openImage(att)}
                                disabled={loadingId === att.id}
                                title={`${att.originalName} · ${fmtSize(att.fileSize)}`}
                                className="relative flex h-16 w-16 items-center justify-center overflow-hidden rounded-xl border border-gray-200 bg-gray-50 text-xs text-gray-400 hover:border-[#e60023] hover:bg-red-50 transition-colors disabled:opacity-60"
                            >
                                {loadingId === att.id
                                    ? <LoaderCircle className="h-4 w-4 animate-spin" />
                                    : <ImagePlus className="h-5 w-5" />}
                            </button>
                        ))}
                    </div>
                </div>
            )}

            {previewUrl && (
                <ImagePreviewModal
                    src={previewUrl}
                    onClose={() => {
                        URL.revokeObjectURL(previewUrl);
                        setPreviewUrl(null);
                    }}
                />
            )}
        </div>
    );
}

// ─── Main page ────────────────────────────────────────────────────────────────

type View = "list" | "new";

export default function ComplaintPage() {
    const [view, setView] = useState<View>("list");
    const [complaints, setComplaints] = useState<Complaint[]>([]);
    const [page, setPage] = useState(0);
    const [totalPages, setTotalPages] = useState(0);
    const [totalElements, setTotalElements] = useState(0);
    const [loading, setLoading] = useState(true);
    const [listError, setListError] = useState<string | null>(null);

    // Form state
    const [subject, setSubject] = useState("");
    const [description, setDescription] = useState("");
    const [files, setFiles] = useState<File[]>([]);
    const [fileError, setFileError] = useState("");
    const [submitting, setSubmitting] = useState(false);
    const [submitDone, setSubmitDone] = useState(false);
    const [submitError, setSubmitError] = useState("");
    const fileInputRef = useRef<HTMLInputElement>(null);

    const loadComplaints = useCallback(async () => {
        setLoading(true);
        setListError(null);
        try {
            const { data } = await apiClient.get<Page<Complaint>>("/api/v1/complaints/me", {
                params: { page, size: 5, sort: "createdAt,desc" },
            });
            setComplaints(data.content);
            setTotalPages(data.totalPages);
            setTotalElements(data.totalElements);
        } catch {
            setListError("Không thể tải danh sách khiếu nại. Vui lòng thử lại.");
        } finally {
            setLoading(false);
        }
    }, [page]);

    useEffect(() => { void loadComplaints(); }, [loadComplaints]);

    const addFiles = (selected: FileList | null) => {
        if (!selected) return;
        const newFiles = Array.from(selected);
        const combined = [...files, ...newFiles];
        if (combined.length > MAX_FILES) {
            setFileError(`Chỉ được đính kèm tối đa ${MAX_FILES} ảnh.`);
            return;
        }
        for (const f of newFiles) {
            if (!ALLOWED_TYPES.includes(f.type)) {
                setFileError("Chỉ chấp nhận ảnh (JPEG, PNG, GIF, WebP, BMP).");
                return;
            }
            if (f.size > MAX_FILE_SIZE_MB * 1024 * 1024) {
                setFileError(`Mỗi ảnh không được vượt quá ${MAX_FILE_SIZE_MB} MB.`);
                return;
            }
        }
        setFileError("");
        setFiles(combined);
    };

    const removeFile = (index: number) => setFiles((prev) => prev.filter((_, i) => i !== index));

    const handleSubmit = async (e: React.FormEvent) => {
        e.preventDefault();
        if (!subject.trim() || !description.trim()) return;
        setSubmitting(true);
        setSubmitError("");
        try {
            const form = new FormData();
            form.append("subject", subject.trim());
            form.append("description", description.trim());
            files.forEach((f) => form.append("attachments", f));
            await apiClient.post("/api/v1/complaints", form, {
                headers: { "Content-Type": "multipart/form-data" },
            });
            setSubmitDone(true);
            setSubject("");
            setDescription("");
            setFiles([]);
            setView("list");
            setPage(0);
            void loadComplaints();
        } catch {
            setSubmitError("Không thể gửi khiếu nại. Vui lòng thử lại.");
        } finally {
            setSubmitting(false);
        }
    };

    return (
        <div className="mx-auto max-w-2xl space-y-6">
            {/* Header */}
            <div className="flex items-center justify-between">
                <div className="flex items-center gap-3">
                    <ShieldAlert className="h-6 w-6 text-[#e60023]" />
                    <h1 className="text-xl font-bold text-gray-900">Khiếu nại</h1>
                </div>
                {view === "list" ? (
                    <Button
                        type="button"
                        variant="brand"
                        className="rounded-xl px-4 text-sm"
                        onClick={() => { setView("new"); setSubmitDone(false); setSubmitError(""); }}
                    >
                        <PlusCircle className="mr-1.5 h-4 w-4" />
                        Gửi khiếu nại
                    </Button>
                ) : (
                    <button
                        type="button"
                        onClick={() => setView("list")}
                        className="flex cursor-pointer items-center gap-1 text-sm font-medium text-gray-500 hover:text-gray-800"
                    >
                        <ChevronLeft className="h-4 w-4" /> Quay lại
                    </button>
                )}
            </div>

            {/* Success banner */}
            {submitDone && (
                <div className="flex items-center gap-2 rounded-xl bg-emerald-50 border border-emerald-200 px-4 py-3 text-sm text-emerald-700">
                    <CheckCircle2 className="h-4 w-4 shrink-0" />
                    Khiếu nại của bạn đã được gửi. Admin sẽ xem xét và phản hồi sớm nhất có thể.
                </div>
            )}

            {/* New complaint form */}
            {view === "new" && (
                <section className="rounded-2xl border border-gray-100 bg-white p-6 shadow-sm">
                    <h2 className="font-bold text-gray-900">Gửi khiếu nại mới</h2>
                    <p className="mt-1 text-sm text-gray-500">
                        Mô tả chi tiết sự cố rò rỉ dữ liệu bạn phát hiện. Bạn có thể đính kèm ảnh chụp màn hình
                        (tối đa {MAX_FILES} ảnh, mỗi ảnh ≤ {MAX_FILE_SIZE_MB} MB).
                    </p>

                    <form className="mt-5 space-y-4" onSubmit={(e) => void handleSubmit(e)}>
                        {/* Subject */}
                        <div>
                            <label htmlFor="cmp-subject" className="block text-sm font-medium text-gray-700">
                                Tiêu đề <span className="text-red-500">*</span>
                            </label>
                            <input
                                id="cmp-subject"
                                type="text"
                                required
                                maxLength={500}
                                value={subject}
                                onChange={(e) => setSubject(e.target.value)}
                                placeholder="Mô tả ngắn gọn sự cố..."
                                className="mt-2 h-11 w-full rounded-xl border border-gray-200 bg-white px-4 text-sm text-gray-900 outline-none transition focus:border-[#e60023] focus:ring-2 focus:ring-[#e60023]/20"
                            />
                        </div>

                        {/* Description */}
                        <div>
                            <label htmlFor="cmp-desc" className="block text-sm font-medium text-gray-700">
                                Mô tả chi tiết <span className="text-red-500">*</span>
                            </label>
                            <textarea
                                id="cmp-desc"
                                required
                                maxLength={10000}
                                rows={6}
                                value={description}
                                onChange={(e) => setDescription(e.target.value)}
                                placeholder="Bạn phát hiện điều gì bất thường? Hãy mô tả rõ thời điểm, nội dung và cách thức..."
                                className="mt-2 w-full rounded-xl border border-gray-200 bg-white px-4 py-3 text-sm text-gray-900 outline-none transition focus:border-[#e60023] focus:ring-2 focus:ring-[#e60023]/20 resize-none"
                            />
                        </div>

                        {/* File upload */}
                        <div>
                            <label className="block text-sm font-medium text-gray-700">
                                Ảnh đính kèm (tuỳ chọn, tối đa {MAX_FILES})
                            </label>
                            <div className="mt-2 flex flex-wrap gap-2">
                                {files.map((file, idx) => (
                                    <div
                                        key={idx}
                                        className="relative flex h-20 w-20 items-center justify-center overflow-hidden rounded-xl border border-gray-200 bg-gray-50"
                                    >
                                        <img
                                            src={URL.createObjectURL(file)}
                                            alt={file.name}
                                            className="h-full w-full object-cover"
                                        />
                                        <button
                                            type="button"
                                            onClick={() => removeFile(idx)}
                                            className="absolute right-0.5 top-0.5 rounded-full bg-black/50 p-0.5 text-white hover:bg-black/70"
                                            aria-label="Xóa ảnh"
                                        >
                                            <X className="h-3 w-3" />
                                        </button>
                                    </div>
                                ))}
                                {files.length < MAX_FILES && (
                                    <button
                                        type="button"
                                        onClick={() => fileInputRef.current?.click()}
                                        className="flex h-20 w-20 cursor-pointer flex-col items-center justify-center gap-1 rounded-xl border-2 border-dashed border-gray-300 text-gray-400 hover:border-[#e60023] hover:text-[#e60023] transition-colors"
                                    >
                                        <ImagePlus className="h-5 w-5" />
                                        <span className="text-[10px] font-medium">Thêm ảnh</span>
                                    </button>
                                )}
                            </div>
                            <input
                                ref={fileInputRef}
                                type="file"
                                accept={ALLOWED_TYPES.join(",")}
                                multiple
                                className="hidden"
                                onChange={(e) => addFiles(e.target.files)}
                            />
                            {fileError && (
                                <p className="mt-1.5 text-xs text-red-600">{fileError}</p>
                            )}
                        </div>

                        {submitError && (
                            <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-600">{submitError}</p>
                        )}

                        <div className="border-t border-gray-100 pt-4">
                            <Button
                                type="submit"
                                variant="brand"
                                className="rounded-xl px-6"
                                disabled={submitting || !subject.trim() || !description.trim()}
                            >
                                {submitting ? (
                                    <><LoaderCircle className="mr-2 h-4 w-4 animate-spin" /> Đang gửi…</>
                                ) : (
                                    <><Send className="mr-2 h-4 w-4" /> Gửi khiếu nại</>
                                )}
                            </Button>
                        </div>
                    </form>
                </section>
            )}

            {/* Complaint list */}
            {view === "list" && (
                <section>
                    <h2 className="mb-3 text-sm font-semibold text-gray-700">
                        Khiếu nại của bạn {totalElements > 0 && <span className="text-gray-400">({totalElements})</span>}
                    </h2>

                    {loading ? (
                        <div className="flex items-center justify-center gap-2 py-16 text-sm text-gray-400">
                            <LoaderCircle className="h-5 w-5 animate-spin" /> Đang tải...
                        </div>
                    ) : listError ? (
                        <div className="flex items-center gap-2 rounded-xl bg-red-50 border border-red-200 px-4 py-3 text-sm text-red-600">
                            <AlertTriangle className="h-4 w-4 shrink-0" />{listError}
                        </div>
                    ) : complaints.length === 0 ? (
                        <div className="flex flex-col items-center gap-3 rounded-2xl border border-dashed border-gray-200 py-16 text-center text-sm text-gray-400">
                            <Clock className="h-8 w-8 text-gray-300" />
                            <p>Bạn chưa có khiếu nại nào.</p>
                        </div>
                    ) : (
                        <div className="space-y-3">
                            {complaints.map((c) => (
                                <ComplaintCard key={c.id} complaint={c} />
                            ))}
                        </div>
                    )}

                    {/* Pagination */}
                    {totalPages > 1 && (
                        <div className="mt-5 flex items-center justify-center gap-3">
                            <button
                                type="button"
                                disabled={page === 0}
                                onClick={() => setPage((p) => p - 1)}
                                className="flex cursor-pointer items-center gap-1 rounded-lg border border-gray-200 px-3 py-1.5 text-sm font-medium text-gray-600 hover:bg-gray-50 disabled:cursor-not-allowed disabled:opacity-40"
                            >
                                <ChevronLeft className="h-4 w-4" /> Trước
                            </button>
                            <span className="text-sm text-gray-500">{page + 1} / {totalPages}</span>
                            <button
                                type="button"
                                disabled={page >= totalPages - 1}
                                onClick={() => setPage((p) => p + 1)}
                                className="flex cursor-pointer items-center gap-1 rounded-lg border border-gray-200 px-3 py-1.5 text-sm font-medium text-gray-600 hover:bg-gray-50 disabled:cursor-not-allowed disabled:opacity-40"
                            >
                                Tiếp <ChevronRight className="h-4 w-4" />
                            </button>
                        </div>
                    )}
                </section>
            )}
        </div>
    );
}

