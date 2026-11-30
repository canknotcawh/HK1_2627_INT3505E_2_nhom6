import { useCallback, useEffect, useState } from "react";
import {
    AlertTriangle,
    CheckCircle2,
    ChevronLeft,
    ChevronRight,
    ImagePlus,
    LoaderCircle,
    RefreshCw,
    ScanSearch,
    ShieldAlert,
    UserRound,
    X,
} from "lucide-react";
import apiClient from "../lib/api-client";
import { actionErrorMessage, listErrorMessage } from "../lib/http-errors";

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
    userId: string;
    userEmail: string;
    userFullName: string;
    subject: string;
    description: string;
    status: ComplaintStatus;
    adminNote: string | null;
    handledById: string | null;
    handledByEmail: string | null;
    handledAt: string | null;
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

const STATUS_OPTIONS: { value: ComplaintStatus | "ALL"; label: string }[] = [
    { value: "ALL", label: "Tất cả" },
    { value: "PENDING", label: "Chờ xử lý" },
    { value: "IN_PROGRESS", label: "Đang xử lý" },
    { value: "RESOLVED", label: "Đã giải quyết" },
    { value: "REJECTED", label: "Bị từ chối" },
];

const STATUS_STYLES: Record<ComplaintStatus, { label: string; cls: string }> = {
    PENDING: { label: "Chờ xử lý", cls: "bg-amber-50 text-amber-700 border-amber-200" },
    IN_PROGRESS: { label: "Đang xử lý", cls: "bg-blue-50 text-blue-700 border-blue-200" },
    RESOLVED: { label: "Đã giải quyết", cls: "bg-emerald-50 text-emerald-700 border-emerald-200" },
    REJECTED: { label: "Bị từ chối", cls: "bg-red-50 text-red-700 border-red-200" },
};

function StatusBadge({ status }: { status: ComplaintStatus }) {
    const s = STATUS_STYLES[status];
    return (
        <span className={`inline-flex items-center rounded-full border px-2.5 py-0.5 text-xs font-medium ${s.cls}`}>
            {s.label}
        </span>
    );
}

// ─── Image preview modal ──────────────────────────────────────────────────────

function ImagePreviewModal({
    src,
    name,
    onClose,
    onScan,
}: {
    src: string;
    name: string;
    onClose: () => void;
    onScan: () => void;
}) {
    return (
        <div
            className="fixed inset-0 z-50 flex items-center justify-center bg-black/75 p-4"
            onClick={onClose}
        >
            <div
                className="relative flex max-h-[90vh] max-w-4xl flex-col overflow-hidden rounded-2xl bg-white shadow-2xl"
                onClick={(e) => e.stopPropagation()}
            >
                {/* Toolbar */}
                <div className="flex items-center justify-between border-b border-gray-100 px-4 py-3">
                    <p className="max-w-xs truncate text-sm font-medium text-gray-700">{name}</p>
                    <div className="flex items-center gap-2">
                        <button
                            type="button"
                            onClick={onScan}
                            title="Scan ảnh (phân tích AI – sẽ tích hợp sau)"
                            className="flex cursor-pointer items-center gap-1.5 rounded-lg bg-blue-600 px-3 py-1.5 text-xs font-semibold text-white hover:bg-blue-700 transition-colors"
                        >
                            <ScanSearch className="h-3.5 w-3.5" />
                            Scan
                        </button>
                        <button
                            type="button"
                            onClick={onClose}
                            className="rounded-lg p-1.5 text-gray-400 hover:bg-gray-100 hover:text-gray-700"
                            aria-label="Đóng"
                        >
                            <X className="h-4 w-4" />
                        </button>
                    </div>
                </div>
                {/* Image */}
                <div className="overflow-auto">
                    <img src={src} alt={name} className="max-h-[75vh] w-auto object-contain" />
                </div>
            </div>
        </div>
    );
}

// ─── Detail / update panel ────────────────────────────────────────────────────

function ComplaintDetail({
    complaint,
    onClose,
    onUpdated,
}: {
    complaint: Complaint;
    onClose: () => void;
    onUpdated: (updated: Complaint) => void;
}) {
    const [status, setStatus] = useState<ComplaintStatus>(complaint.status);
    const [adminNote, setAdminNote] = useState(complaint.adminNote ?? "");
    const [saving, setSaving] = useState(false);
    const [saveError, setSaveError] = useState("");
    const [saved, setSaved] = useState(false);

    // Attachment preview
    const [previewUrl, setPreviewUrl] = useState<string | null>(null);
    const [previewName, setPreviewName] = useState("");
    const [loadingAttId, setLoadingAttId] = useState<string | null>(null);
    const [scanMsg, setScanMsg] = useState<string | null>(null);

    const openImage = async (att: AttachmentInfo) => {
        setLoadingAttId(att.id);
        try {
            const resp = await apiClient.get<Blob>(
                `/admin/complaints/attachments/${att.id}`,
                { responseType: "blob" }
            );
            setPreviewUrl(URL.createObjectURL(resp.data));
            setPreviewName(att.originalName);
        } catch {
            /* ignore */
        } finally {
            setLoadingAttId(null);
        }
    };

    const handleScan = () => {
        // Placeholder – will be replaced by actual AI image analysis integration
        setScanMsg("Tính năng Scan AI đang được tích hợp. Vui lòng quay lại sau.");
    };

    const handleSave = async () => {
        setSaving(true);
        setSaveError("");
        setSaved(false);
        try {
            const { data } = await apiClient.patch<Complaint>(`/admin/complaints/${complaint.id}`, {
                status,
                adminNote: adminNote.trim() || null,
            });
            setSaved(true);
            onUpdated(data);
        } catch (err) {
            setSaveError(actionErrorMessage(err));
        } finally {
            setSaving(false);
        }
    };

    return (
        <div className="fixed inset-0 z-40 flex items-start justify-end bg-black/40 p-4" onClick={onClose}>
            <div
                className="relative h-full max-h-[calc(100vh-2rem)] w-full max-w-lg overflow-y-auto rounded-2xl bg-white shadow-2xl"
                onClick={(e) => e.stopPropagation()}
            >
                {/* Header */}
                <div className="sticky top-0 z-10 flex items-center justify-between border-b border-gray-100 bg-white px-5 py-4">
                    <h2 className="font-bold text-gray-900">Chi tiết khiếu nại</h2>
                    <button
                        type="button"
                        onClick={onClose}
                        className="rounded-lg p-1.5 text-gray-400 hover:bg-gray-100 hover:text-gray-700"
                    >
                        <X className="h-4 w-4" />
                    </button>
                </div>

                <div className="space-y-5 p-5">
                    {/* User info */}
                    <div className="flex items-center gap-3 rounded-xl border border-gray-100 bg-gray-50 px-4 py-3">
                        <UserRound className="h-8 w-8 shrink-0 text-gray-400" />
                        <div>
                            <p className="font-semibold text-gray-900">{complaint.userFullName}</p>
                            <p className="text-xs text-gray-500">{complaint.userEmail}</p>
                        </div>
                        <StatusBadge status={complaint.status} />
                    </div>

                    {/* Subject + time */}
                    <div>
                        <p className="text-xs font-medium uppercase tracking-wide text-gray-400">Tiêu đề</p>
                        <p className="mt-1 font-semibold text-gray-900">{complaint.subject}</p>
                        <p className="mt-0.5 text-xs text-gray-400">{fmtDate(complaint.createdAt)}</p>
                    </div>

                    {/* Description */}
                    <div>
                        <p className="text-xs font-medium uppercase tracking-wide text-gray-400">Mô tả</p>
                        <p className="mt-1 whitespace-pre-wrap text-sm text-gray-700">{complaint.description}</p>
                    </div>

                    {/* Attachments */}
                    {complaint.attachments.length > 0 && (
                        <div>
                            <p className="mb-2 text-xs font-medium uppercase tracking-wide text-gray-400">
                                Ảnh đính kèm ({complaint.attachments.length})
                            </p>
                            <div className="flex flex-wrap gap-2">
                                {complaint.attachments.map((att) => (
                                    <button
                                        key={att.id}
                                        type="button"
                                        onClick={() => void openImage(att)}
                                        disabled={loadingAttId === att.id}
                                        title={`${att.originalName} · ${fmtSize(att.fileSize)}`}
                                        className="relative flex h-20 w-20 items-center justify-center overflow-hidden rounded-xl border border-gray-200 bg-gray-50 hover:border-blue-400 hover:bg-blue-50 transition-colors disabled:opacity-60"
                                    >
                                        {loadingAttId === att.id
                                            ? <LoaderCircle className="h-4 w-4 animate-spin text-gray-400" />
                                            : <ImagePlus className="h-5 w-5 text-gray-400" />}
                                        <span className="absolute bottom-1 left-0 right-0 truncate px-1 text-center text-[9px] text-gray-400">
                                            {att.originalName}
                                        </span>
                                    </button>
                                ))}
                            </div>
                            {scanMsg && (
                                <p className="mt-2 rounded-lg bg-blue-50 px-3 py-2 text-xs text-blue-700">{scanMsg}</p>
                            )}
                        </div>
                    )}

                    {/* Divider */}
                    <hr className="border-gray-100" />

                    {/* Admin actions */}
                    <div className="space-y-3">
                        <p className="text-xs font-medium uppercase tracking-wide text-gray-400">Xử lý khiếu nại</p>

                        {/* Status select */}
                        <div>
                            <label className="block text-sm font-medium text-gray-700">Trạng thái</label>
                            <select
                                value={status}
                                onChange={(e) => setStatus(e.target.value as ComplaintStatus)}
                                className="mt-2 h-10 w-full rounded-xl border border-gray-200 bg-white px-3 text-sm text-gray-900 outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20"
                            >
                                {STATUS_OPTIONS.filter((o) => o.value !== "ALL").map((o) => (
                                    <option key={o.value} value={o.value}>{o.label}</option>
                                ))}
                            </select>
                        </div>

                        {/* Admin note */}
                        <div>
                            <label className="block text-sm font-medium text-gray-700">Ghi chú phản hồi</label>
                            <textarea
                                rows={4}
                                maxLength={5000}
                                value={adminNote}
                                onChange={(e) => setAdminNote(e.target.value)}
                                placeholder="Ghi chú phản hồi cho người dùng (tuỳ chọn)..."
                                className="mt-2 w-full resize-none rounded-xl border border-gray-200 bg-white px-3 py-2.5 text-sm text-gray-900 outline-none focus:border-blue-500 focus:ring-2 focus:ring-blue-500/20"
                            />
                        </div>

                        {saved && (
                            <div className="flex items-center gap-2 rounded-xl bg-emerald-50 px-3 py-2 text-sm text-emerald-700">
                                <CheckCircle2 className="h-4 w-4 shrink-0" /> Đã lưu thành công.
                            </div>
                        )}
                        {saveError && (
                            <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-600">{saveError}</p>
                        )}

                        <button
                            type="button"
                            onClick={() => void handleSave()}
                            disabled={saving}
                            className="flex w-full cursor-pointer items-center justify-center gap-2 rounded-xl bg-blue-600 py-2.5 text-sm font-semibold text-white hover:bg-blue-700 disabled:opacity-60 transition-colors"
                        >
                            {saving
                                ? <><LoaderCircle className="h-4 w-4 animate-spin" /> Đang lưu…</>
                                : "Lưu"}
                        </button>

                        {complaint.handledByEmail && (
                            <p className="text-center text-xs text-gray-400">
                                Lần cuối xử lý bởi <span className="font-medium">{complaint.handledByEmail}</span>
                                {complaint.handledAt && <> · {fmtDate(complaint.handledAt)}</>}
                            </p>
                        )}
                    </div>
                </div>
            </div>

            {/* Full-screen image preview */}
            {previewUrl && (
                <ImagePreviewModal
                    src={previewUrl}
                    name={previewName}
                    onClose={() => {
                        URL.revokeObjectURL(previewUrl);
                        setPreviewUrl(null);
                        setScanMsg(null);
                    }}
                    onScan={handleScan}
                />
            )}
        </div>
    );
}

// ─── Main page ────────────────────────────────────────────────────────────────

const PAGE_SIZE = 15;

export default function ComplaintManagement() {
    const [complaints, setComplaints] = useState<Complaint[]>([]);
    const [page, setPage] = useState(0);
    const [totalPages, setTotalPages] = useState(0);
    const [totalElements, setTotalElements] = useState(0);
    const [loading, setLoading] = useState(true);
    const [error, setError] = useState<string | null>(null);
    const [statusFilter, setStatusFilter] = useState<ComplaintStatus | "ALL">("ALL");
    const [selected, setSelected] = useState<Complaint | null>(null);

    const loadComplaints = useCallback(async () => {
        setLoading(true);
        setError(null);
        try {
            const params: Record<string, unknown> = { page, size: PAGE_SIZE, sort: "createdAt,desc" };
            if (statusFilter !== "ALL") params.status = statusFilter;
            const { data } = await apiClient.get<Page<Complaint>>("/admin/complaints", { params });
            setComplaints(data.content);
            setTotalPages(data.totalPages);
            setTotalElements(data.totalElements);
        } catch (err) {
            setError(listErrorMessage(err));
        } finally {
            setLoading(false);
        }
    }, [page, statusFilter]);

    useEffect(() => { void loadComplaints(); }, [loadComplaints]);

    // Reset page when filter changes
    useEffect(() => { setPage(0); }, [statusFilter]);

    const handleUpdated = (updated: Complaint) => {
        setComplaints((prev) => prev.map((c) => (c.id === updated.id ? updated : c)));
        setSelected(updated);
    };

    return (
        <div className="space-y-5">
            {/* Page header */}
            <div className="flex flex-wrap items-center justify-between gap-3">
                <div className="flex items-center gap-3">
                    <ShieldAlert className="h-6 w-6 text-red-600" />
                    <div>
                        <h1 className="text-lg font-bold text-neutral-900">Quản lý khiếu nại</h1>
                    </div>
                </div>
                <button
                    type="button"
                    onClick={() => void loadComplaints()}
                    className="flex cursor-pointer items-center gap-1.5 rounded-lg border border-neutral-200 px-3 py-1.5 text-sm font-medium text-neutral-600 hover:bg-neutral-50 transition-colors"
                >
                    <RefreshCw className="h-3.5 w-3.5" /> Làm mới
                </button>
            </div>

            {/* Filter tabs */}
            <div className="flex flex-wrap gap-2">
                {STATUS_OPTIONS.map((opt) => (
                    <button
                        key={opt.value}
                        type="button"
                        onClick={() => setStatusFilter(opt.value)}
                        className={`rounded-lg px-3 py-1.5 text-xs font-medium transition-colors ${statusFilter === opt.value
                            ? "bg-blue-600 text-white"
                            : "border border-neutral-200 text-neutral-600 hover:bg-neutral-50"
                            }`}
                    >
                        {opt.label}
                    </button>
                ))}
                <span className="ml-auto text-xs text-neutral-400 self-center">
                    {totalElements} khiếu nại
                </span>
            </div>

            {/* Table */}
            {loading ? (
                <div className="flex items-center justify-center gap-2 py-16 text-sm text-neutral-400">
                    <LoaderCircle className="h-5 w-5 animate-spin" /> Đang tải...
                </div>
            ) : error ? (
                <div className="flex items-center gap-2 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm text-red-600">
                    <AlertTriangle className="h-4 w-4 shrink-0" /> {error}
                </div>
            ) : complaints.length === 0 ? (
                <div className="flex flex-col items-center gap-3 rounded-2xl border border-dashed border-neutral-200 py-20 text-center text-sm text-neutral-400">
                    <ShieldAlert className="h-8 w-8 text-neutral-300" />
                    <p>Không có khiếu nại nào{statusFilter !== "ALL" ? " cho bộ lọc này" : ""}.</p>
                </div>
            ) : (
                <div className="overflow-hidden rounded-2xl border border-neutral-100 bg-white shadow-sm">
                    <table className="min-w-full divide-y divide-neutral-100 text-sm">
                        <thead className="bg-neutral-50">
                            <tr>
                                <th className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wide text-neutral-500">Người dùng</th>
                                <th className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wide text-neutral-500">Tiêu đề</th>
                                <th className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wide text-neutral-500">Trạng thái</th>
                                <th className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wide text-neutral-500">Ảnh</th>
                                <th className="px-4 py-3 text-left text-xs font-semibold uppercase tracking-wide text-neutral-500">Ngày gửi</th>
                                <th className="px-4 py-3" />
                            </tr>
                        </thead>
                        <tbody className="divide-y divide-neutral-50">
                            {complaints.map((c) => (
                                <tr
                                    key={c.id}
                                    className="cursor-pointer hover:bg-neutral-50 transition-colors"
                                    onClick={() => setSelected(c)}
                                >
                                    <td className="px-4 py-3">
                                        <p className="font-medium text-neutral-900">{c.userFullName}</p>
                                        <p className="text-xs text-neutral-400">{c.userEmail}</p>
                                    </td>
                                    <td className="max-w-[200px] px-4 py-3">
                                        <p className="truncate font-medium text-neutral-900">{c.subject}</p>
                                        <p className="mt-0.5 truncate text-xs text-neutral-400">{c.description}</p>
                                    </td>
                                    <td className="px-4 py-3">
                                        <StatusBadge status={c.status} />
                                    </td>
                                    <td className="px-4 py-3 text-neutral-500">
                                        {c.attachments.length > 0
                                            ? <span className="flex items-center gap-1"><ImagePlus className="h-3.5 w-3.5" />{c.attachments.length}</span>
                                            : <span className="text-neutral-300">—</span>}
                                    </td>
                                    <td className="px-4 py-3 text-xs text-neutral-500 whitespace-nowrap">
                                        {fmtDate(c.createdAt)}
                                    </td>
                                    <td className="px-4 py-3 text-right">
                                        <span className="text-xs font-medium text-blue-600 hover:underline">
                                            Xem
                                        </span>
                                    </td>
                                </tr>
                            ))}
                        </tbody>
                    </table>
                </div>
            )}

            {/* Pagination */}
            {totalPages > 1 && (
                <div className="flex items-center justify-center gap-3">
                    <button
                        type="button"
                        disabled={page === 0}
                        onClick={() => setPage((p) => p - 1)}
                        className="flex cursor-pointer items-center gap-1 rounded-lg border border-neutral-200 px-3 py-1.5 text-sm font-medium text-neutral-600 hover:bg-neutral-50 disabled:cursor-not-allowed disabled:opacity-40"
                    >
                        <ChevronLeft className="h-4 w-4" /> Trước
                    </button>
                    <span className="text-sm text-neutral-500">{page + 1} / {totalPages}</span>
                    <button
                        type="button"
                        disabled={page >= totalPages - 1}
                        onClick={() => setPage((p) => p + 1)}
                        className="flex cursor-pointer items-center gap-1 rounded-lg border border-neutral-200 px-3 py-1.5 text-sm font-medium text-neutral-600 hover:bg-neutral-50 disabled:cursor-not-allowed disabled:opacity-40"
                    >
                        Tiếp <ChevronRight className="h-4 w-4" />
                    </button>
                </div>
            )}

            {/* Detail slide-over */}
            {selected && (
                <ComplaintDetail
                    complaint={selected}
                    onClose={() => setSelected(null)}
                    onUpdated={handleUpdated}
                />
            )}
        </div>
    );
}

