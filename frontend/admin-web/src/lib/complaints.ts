import apiClient from "./api-client";

export type ComplaintStatus = "PENDING" | "APPROVED" | "REJECTED";
export type ComplaintKind = "SUSPENDED" | "TOKEN_REVOKED" | "OTHER";

export type Complaint = {
  id: string;
  code: string;
  userId: string | null;
  email: string;
  fullName: string;
  kind: ComplaintKind;
  message: string;
  status: ComplaintStatus;
  adminResponse: string | null;
  resolvedByEmail: string | null;
  resolvedAt: string | null;
  reactivated: boolean;
  /** Tài khoản của người khiếu nại đang bị tạm khóa: chỉ khi đó mới có thể mở khóa kèm quyết định. */
  accountSuspended: boolean;
  createdAt: string;
};

export type ComplaintPage = {
  content: Complaint[];
  page: { size: number; number: number; totalElements: number; totalPages: number };
};

export const KIND_LABEL: Record<ComplaintKind, string> = {
  SUSPENDED: "Bị tạm khóa tài khoản",
  TOKEN_REVOKED: "Bị thu hồi liên kết đọc",
  OTHER: "Lý do khác",
};

export const STATUS_LABEL: Record<ComplaintStatus, string> = {
  PENDING: "Chờ xử lý",
  APPROVED: "Đã chấp thuận",
  REJECTED: "Đã từ chối",
};

export async function listComplaints(page: number, status: ComplaintStatus | "", signal?: AbortSignal) {
  const response = await apiClient.get<ComplaintPage>("/admin/complaints", {
    params: { page, ...(status ? { status } : {}) },
    signal,
  });
  return response.data;
}

export async function resolveComplaint(
  id: string,
  body: { decision: "APPROVED" | "REJECTED"; response: string; reactivate: boolean },
) {
  const response = await apiClient.post<Complaint>(`/admin/complaints/${id}/resolve`, body);
  return response.data;
}
