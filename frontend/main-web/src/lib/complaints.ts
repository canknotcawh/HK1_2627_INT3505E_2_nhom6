import { isAxiosError } from "axios";
import apiClient from "./api-client";

export type ComplaintKind = "SUSPENDED" | "TOKEN_REVOKED" | "OTHER";
export type ComplaintStatus = "PENDING" | "APPROVED" | "REJECTED";

export type ComplaintInput = { email: string; fullName: string; kind: ComplaintKind; message: string };
export type ComplaintLookup = {
  code: string;
  status: ComplaintStatus;
  adminResponse: string | null;
  createdAt: string;
  resolvedAt: string | null;
};

export const KIND_LABEL: Record<ComplaintKind, string> = {
  SUSPENDED: "Tài khoản của tôi bị tạm khóa",
  TOKEN_REVOKED: "Liên kết đọc sách của tôi bị thu hồi",
  OTHER: "Lý do khác liên quan đến xử lý rò rỉ",
};

export async function submitComplaint(input: ComplaintInput): Promise<string> {
  const response = await apiClient.post<{ code: string }>("/api/v1/public/complaints", input);
  return response.data.code;
}

export async function lookupComplaint(code: string, email: string): Promise<ComplaintLookup> {
  const response = await apiClient.get<ComplaintLookup>("/api/v1/public/complaints/status", { params: { code, email } });
  return response.data;
}

export function complaintErrorMessage(error: unknown): string {
  if (!isAxiosError<{ code?: string }>(error) || !error.response) return "Không kết nối được máy chủ. Vui lòng thử lại.";
  const code = error.response.data?.code;
  if (code === "COMPLAINT_ALREADY_PENDING") return "Email này đã có một khiếu nại đang chờ xem xét. Hãy tra cứu bằng mã đã nhận.";
  if (code === "COMPLAINT_NOT_FOUND") return "Không tìm thấy khiếu nại. Kiểm tra lại mã và email đã dùng khi gửi.";
  if (error.response.status === 400) return "Thông tin chưa hợp lệ: nội dung cần từ 20 ký tự và email phải đúng định dạng.";
  return "Có lỗi xảy ra. Vui lòng thử lại.";
}
