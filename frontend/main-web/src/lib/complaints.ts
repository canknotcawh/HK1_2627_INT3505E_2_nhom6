import { isAxiosError } from "axios";
import apiClient from "./api-client";

/** Lý do là mã cố định (khớp backend) để sau này xử lý tự động theo từng loại. */
export type ComplaintReason = "FOUND_ONLINE" | "SOCIAL_SHARE" | "SOLD_COPY" | "WATERMARK_SEEN" | "OTHER";
export type ComplaintStatus = "PENDING" | "CONFIRMED" | "DISMISSED";

export const REASONS: Array<{ value: ComplaintReason; title: string; hint: string }> = [
  { value: "FOUND_ONLINE", title: "Thấy nội dung sách trên website khác", hint: "Trang đọc online, kho tài liệu, blog hoặc diễn đàn." },
  { value: "SOCIAL_SHARE", title: "Thấy được chia sẻ trên mạng xã hội hoặc nhóm chat", hint: "Facebook, Zalo, Telegram, Discord…" },
  { value: "SOLD_COPY", title: "Thấy bản sao đang được bán hoặc phát tán", hint: "Sàn thương mại, file PDF được rao bán." },
  { value: "WATERMARK_SEEN", title: "Ảnh có chữ watermark của thư viện", hint: "Thấy email hoặc mã CNR in chìm trên ảnh trang sách." },
  { value: "OTHER", title: "Lý do khác", hint: "Mô tả ngắn bên dưới." },
];

export const MAX_IMAGE_BYTES = 5 * 1024 * 1024;
export const IMAGE_TYPES = ["image/png", "image/jpeg", "image/webp"];

export type ComplaintInput = {
  email: string;
  fullName: string;
  reason: ComplaintReason;
  bookId: string | null;
  sourceUrl: string;
  description: string;
  image: File;
};
export type ComplaintLookup = {
  code: string;
  status: ComplaintStatus;
  adminResponse: string | null;
  createdAt: string;
  resolvedAt: string | null;
};

export async function submitComplaint(input: ComplaintInput): Promise<string> {
  const form = new FormData();
  form.set("email", input.email);
  form.set("fullName", input.fullName);
  form.set("reason", input.reason);
  if (input.bookId) form.set("bookId", input.bookId);
  if (input.sourceUrl.trim()) form.set("sourceUrl", input.sourceUrl.trim());
  if (input.description.trim()) form.set("description", input.description.trim());
  form.set("image", input.image);
  const response = await apiClient.post<{ code: string }>("/api/v1/public/complaints", form);
  return response.data.code;
}

export type MyComplaint = {
  code: string;
  reason: ComplaintReason;
  bookTitle: string | null;
  status: ComplaintStatus;
  adminResponse: string | null;
  createdAt: string;
  resolvedAt: string | null;
  /** Đã có kết quả mà độc giả chưa mở xem. */
  unread: boolean;
};

/** Phát khi độc giả đã xem kết quả để thanh điều hướng cập nhật chấm báo. */
export const COMPLAINTS_SEEN_EVENT = "complaints:seen";

export async function listMyComplaints(): Promise<MyComplaint[]> {
  const response = await apiClient.get<MyComplaint[]>("/api/v1/users/me/complaints");
  return response.data;
}

export async function fetchUnreadComplaintCount(): Promise<number> {
  const response = await apiClient.get<{ count: number }>("/api/v1/users/me/complaints/unread-count");
  return response.data.count;
}

export async function markComplaintsSeen(): Promise<void> {
  await apiClient.patch("/api/v1/users/me/complaints", { unread: false });
  window.dispatchEvent(new Event(COMPLAINTS_SEEN_EVENT));
}

export async function lookupComplaint(code: string, email: string): Promise<ComplaintLookup> {
  const response = await apiClient.get<ComplaintLookup>(`/api/v1/public/complaints/${encodeURIComponent(code)}`, { params: { email } });
  return response.data;
}

export function complaintErrorMessage(error: unknown): string {
  if (!isAxiosError<{ code?: string }>(error) || !error.response) return "Không kết nối được máy chủ. Vui lòng thử lại.";
  const code = error.response.data?.code;
  if (code === "COMPLAINT_TOO_MANY_PENDING") return "Bạn đã có nhiều báo cáo đang chờ xử lý. Hãy đợi kết quả rồi gửi tiếp.";
  if (code === "COMPLAINT_NOT_FOUND") return "Không tìm thấy báo cáo. Kiểm tra lại mã và email đã dùng khi gửi.";
  if (code === "COMPLAINT_IMAGE_INVALID") return "Ảnh phải là PNG, JPG hoặc WebP và không quá 5 MB.";
  if (error.response.status === 413) return "Ảnh quá lớn. Hãy chọn ảnh nhỏ hơn 5 MB.";
  if (error.response.status === 400) return "Thông tin chưa hợp lệ. Kiểm tra email, lý do và ảnh rồi thử lại.";
  return "Có lỗi xảy ra. Vui lòng thử lại.";
}
