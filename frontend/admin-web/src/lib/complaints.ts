import apiClient from "./api-client";

export type ComplaintStatus = "PENDING" | "CONFIRMED" | "DISMISSED";
export type ComplaintReason = "FOUND_ONLINE" | "SOCIAL_SHARE" | "SOLD_COPY" | "WATERMARK_SEEN" | "OTHER";

export type Complaint = {
  id: string;
  code: string;
  reporterUserId: string | null;
  reporterEmail: string;
  reporterName: string;
  reason: ComplaintReason;
  bookId: string | null;
  bookTitle: string | null;
  sourceUrl: string | null;
  description: string | null;
  status: ComplaintStatus;
  adminResponse: string | null;
  resolvedByEmail: string | null;
  resolvedAt: string | null;
  createdAt: string;
};

export type ComplaintPage = {
  content: Complaint[];
  page: { size: number; number: number; totalElements: number; totalPages: number };
};

export const REASON_LABEL: Record<ComplaintReason, string> = {
  FOUND_ONLINE: "Thấy trên website khác",
  SOCIAL_SHARE: "Thấy trên mạng xã hội / nhóm chat",
  SOLD_COPY: "Thấy bản sao bị bán / phát tán",
  WATERMARK_SEEN: "Ảnh có watermark của thư viện",
  OTHER: "Lý do khác",
};

export const STATUS_LABEL: Record<ComplaintStatus, string> = {
  PENDING: "Chờ xử lý",
  CONFIRMED: "Đã xác nhận",
  DISMISSED: "Không đủ cơ sở",
};

export async function listComplaints(page: number, status: ComplaintStatus | "", signal?: AbortSignal) {
  const response = await apiClient.get<ComplaintPage>("/admin/complaints", {
    params: { page, ...(status ? { status } : {}) },
    signal,
  });
  return response.data;
}

/** Ảnh bằng chứng cần token đăng nhập nên tải dạng blob rồi mới hiển thị. */
export async function fetchComplaintImage(id: string, signal?: AbortSignal): Promise<Blob> {
  const response = await apiClient.get<Blob>(`/admin/complaints/${id}/image`, { responseType: "blob", signal });
  return response.data;
}

export async function resolveComplaint(id: string, body: { decision: "CONFIRMED" | "DISMISSED"; response: string }) {
  const response = await apiClient.patch<Complaint>(`/admin/complaints/${id}`,
    { status: body.decision, adminResponse: body.response });
  return response.data;
}
