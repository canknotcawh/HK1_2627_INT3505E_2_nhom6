import { isAxiosError } from "axios";
import apiClient from "./api-client";

export type RiskLevel = "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";

export type AnalyzeLeakPayload = {
  from?: string;
  to?: string;
  book_id?: string | null;
  top_k?: number;
  /** Canary token đọc được trên ảnh rò: người đọc của token được tính thêm bằng chứng "khớp canary" và liệt kê đầu bảng */
  direct_match_token_id?: string;
  /** Trang xuất hiện trong ảnh rò: có thì hệ thống kiểm tra ai đã xem đúng trang đó */
  page_number?: number;
  /** Thời điểm ảnh được chụp (ISO): có thì hệ thống kiểm tra ai đọc gần thời điểm đó */
  captured_at?: string;
};

export type EvidenceStrength = "very_strong" | "strong" | "medium" | "weak";

/** Một dòng bằng chứng của một người; điểm của mọi dòng cộng lại bằng raw_score. */
export type EvidenceItem = {
  kind: "canary-match" | "behavior" | "multi-ip" | string;
  group?: string | null;
  label: string;
  points: number;
  count: number;
  strength: EvidenceStrength;
};

/** Bằng chứng mà hệ thống chưa có dữ liệu để tính. */
export type UnavailableEvidence = { kind: string; label: string; reason?: string };

/** Thông tin về ảnh rò mà admin đã cung cấp; null khi không nhập. */
export type ImageSignals = { page_number: number | null; captured_at: string | null };

/** none: ảnh không có mã; consistent: người khớp canary cũng điểm cao nhất; review / conflict: có người điểm cao hơn. */
export type Consistency = "none" | "consistent" | "review" | "conflict";

/** outscored_by_others: người khớp canary bị người khác vượt điểm; outscores_canary: người vượt điểm người khớp canary. */
export type ConflictFlag = "outscored_by_others" | "outscores_canary";

export type SuspectRankItem = {
  rank: number;
  /** Mã trên ảnh rò trỏ tới người này: liệt kê đầu bảng, điểm vẫn tính trung thực như mọi người */
  direct_match: boolean;
  /** Có người điểm cao hơn người khớp canary (hoặc chính người đó); các trường mới này vắng ở kết quả cũ trong lịch sử. */
  conflict_flag?: ConflictFlag | null;
  evidence?: EvidenceItem[];
  supporting_evidence?: string[];
  missing_evidence?: string[];
  conflicts?: string[];
  suggested_checks?: string[];
  user_id: string;
  email: string;
  full_name: string;
  user_status: string;
  /** Re(w) trên thang 0-100. */
  deterministic_score: number;
  /** Re(w) chưa quy đổi: tổng breakdown và context_points. */
  raw_score: number;
  max_session_score: number;
  suspicious_session_count: number;
  /** Mức rủi ro theo điểm, do code tính. */
  score_risk_level: RiskLevel;
  /** Nhận định của AI; null khi AI không trả nhận định cho người này. */
  risk_level: RiskLevel | null;
  confidence: number | null;
  /** AI đánh giá rủi ro cao hơn mức theo điểm. */
  ai_above_score: boolean;
  breakdown: Record<string, number>;
  /** Điểm ngữ cảnh cộng vào Re(w), ví dụ { "multi-ip": 3 }. */
  context_points: Record<string, number>;
  raw_counts: Record<string, number>;
  capped_counts: Record<string, number>;
  detected_combinations: string[];
  reasoning: string;
};

export type LeakAnalysisResponse = {
  window: {
    from: string;
    to: string;
    book_id: string | null;
  };
  total_candidates_evaluated: number;
  model: string;
  summary: string;
  consistency?: Consistency;
  unavailable_evidence?: UnavailableEvidence[];
  image_signals?: ImageSignals;
  ranked_suspects: SuspectRankItem[];
};

// Analysis runs up to 3 Gemini models in turn (20s each) behind the LMS proxy, so allow more
// time than the default request.
const ANALYZE_TIMEOUT_MS = 100_000;

/** Calls the AI service through the LMS backend proxy (admin JWT + ROLE_ADMIN enforced there). */
export async function analyzeLeakPredictions(
  payload: AnalyzeLeakPayload,
): Promise<LeakAnalysisResponse> {
  const response = await apiClient.post<LeakAnalysisResponse>(
    "/admin/leak-predictions/analyze",
    payload,
    { timeout: ANALYZE_TIMEOUT_MS },
  );
  investigationSaved.dispatchEvent(new Event("saved"));
  return response.data;
}

/** Một lần điều tra đã lưu (camelCase); `result` chỉ có khi xem chi tiết, là nguyên phản hồi của /analyze */
export type LeakInvestigation = {
  id: string;
  createdAt: string;
  adminId?: string;
  adminEmail?: string;
  bookId?: string;
  bookTitle?: string;
  directMatchTokenId?: string;
  windowFrom: string;
  windowTo: string;
  model: string;
  candidateCount: number;
  suspectCount: number;
  topSuspectUserId?: string;
  topSuspectEmail?: string;
  topSuspectScore?: number;
  summary: string;
  result?: LeakAnalysisResponse;
};

export type LeakInvestigationPage = {
  content: LeakInvestigation[];
  page: { size: number; number: number; totalElements: number; totalPages: number };
};

/** Phát sau mỗi lần phân tích thành công (backend đã lưu vào lịch sử) để danh sách lịch sử tự tải lại */
export const investigationSaved = new EventTarget();

export async function listLeakInvestigations(page: number, signal?: AbortSignal): Promise<LeakInvestigationPage> {
  const response = await apiClient.get<LeakInvestigationPage>("/admin/leak-predictions/investigations", {
    params: { page },
    signal,
  });
  return response.data;
}

export async function getLeakInvestigation(id: string, signal?: AbortSignal): Promise<LeakInvestigation> {
  const response = await apiClient.get<LeakInvestigation>(`/admin/leak-predictions/investigations/${id}`, { signal });
  return response.data;
}

const aiErrorMessages: Record<string, string> = {
  AI_SERVICE_UNREACHABLE: "Backend không kết nối được AI service (ai-leak-predictor, cổng 6767). Hãy chắc chắn service đang chạy.",
  AI_SERVICE_NOT_CONFIGURED: "Backend chưa cấu hình AI_LEAK_INTERNAL_API_KEY nên tính năng AI đang tắt.",
  AI_SERVICE_AUTH_FAILED: "AI service từ chối khóa nội bộ: AI_LEAK_INTERNAL_API_KEY (backend) phải trùng INTERNAL_API_KEY (AI service).",
  RATE_LIMITED: "Bạn chạy phân tích quá nhiều lần trong 1 phút. Vui lòng đợi rồi thử lại.",
};

export function formatAiError(error: unknown): string {
  if (isAxiosError<{ code?: string; message?: string }>(error)) {
    if (error.code === "ECONNABORTED") {
      return "Phân tích quá thời gian chờ. Gemini có thể đang quá tải, vui lòng thử lại sau.";
    }
    if (error.response?.status === 401 || error.response?.status === 403) {
      return "Phiên đăng nhập không còn quyền quản trị. Hãy đăng nhập lại bằng tài khoản admin.";
    }
    const data = error.response?.data;
    if (data?.code && aiErrorMessages[data.code]) {
      return aiErrorMessages[data.code];
    }
    if (data?.message) {
      return data.message;
    }
    if (!error.response) {
      return "Không kết nối được backend. Kiểm tra backend ở cổng 8080.";
    }
    return `Backend trả lỗi HTTP ${error.response.status}.`;
  }
  return error instanceof Error ? error.message : "Không thể chạy phân tích AI.";
}

/** Chữ watermark AI đọc được trên ảnh rò và các canary token khớp (gợi ý cần người điều tra kiểm chứng). */
export type WatermarkTrace = {
  read: { emails: string[]; cnrCodes: string[]; datetimes: string[] };
  candidates: Array<{
    tokenId: string;
    code: string;
    email: string;
    fullName: string;
    bookId: string;
    bookTitle: string;
    issuedAt: string | null;
    emailMatch: boolean;
    codeMatch: "FULL" | "PARTIAL" | "NONE";
  }>;
};

export async function readWatermark(image: Blob): Promise<WatermarkTrace> {
  const response = await apiClient.post<WatermarkTrace>("/admin/leak-predictions/read-watermark", image, {
    headers: { "Content-Type": image.type },
    timeout: 120_000,
  });
  return response.data;
}
