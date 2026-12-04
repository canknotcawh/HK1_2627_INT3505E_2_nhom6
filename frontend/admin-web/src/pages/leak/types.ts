export type PreviewLog = {
  fingerprint: string;
  bookId: string;
  bookTitle: string;
  userId: string | null;
  canaryTokenId?: string | null;
  canaryCode?: string | null;
  readerName: string | null;
  createdAt: string;
  expiresAt: string;
  pageNumbers?: number[];
};

export type Box = {
  x: number;
  y: number;
  width: number;
  height: number;
};

export type Region = Box & {
  fingerprint: string | null;
  pageNumber: number | null;
  correctedCodewords: number | null;
  cell?: { row: number; column: number } | null;
  original?: Box | null;
};

export type Alignment = { pageNumber: number; x: number; y: number };

export type Analysis = {
  analysisId: string;
  status: "QR_ONLY" | "CONFLICT" | "NOT_DETECTED";
  qrTokens: string[];
  qrRegions: Region[];
  diagnostics?: {
    width: number;
    height: number;
  };
  session: PreviewLog | null;
  alignment: Alignment | null;
  coverage?: { pageNumber: number; suspect: Box; original: Box } | null;
};

export type LeakResult = {
  status: string;
  top1?: string;
  scores?: Record<string, number>;
  z?: Record<string, number>;
  topZMargin?: number;
  elapsedMs: number;
  bookTitle?: string;
  pageNumber?: number;
  bookId?: string;
  pdfVersion?: string;
  coverage?: { suspect: Box; original: Box };
};

export type LogPage = {
  content: PreviewLog[];
  page: { number: number; totalPages: number };
};

export type Filters = { q: string; from: string; to: string; canary: "" | "true" | "false" };

export type CanaryCodeToken = {
  id: string;
  tokenPrefix: string;
  purpose: "READ" | "PREVIEW";
  issuedAt: string;
  book: { id: string; title: string };
  user: { id: string; email: string; fullName: string };
};

export const noFilters: Filters = { q: "", from: "", to: "", canary: "" };

export const logPath = "/admin/book-preview-logs";
export const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "medium" });
export const inputClass = "h-10 min-w-0 flex-1 rounded-lg border border-input bg-background px-3 text-sm focus-visible:outline-2 focus-visible:outline-ring";
export const positiveColor = "text-green-700 dark:text-green-400";
export const negativeColor = "text-red-700 dark:text-red-400";

export const leakStatus: Record<string, string> = {
  qr_match: "100%",
  qr_conflict: "Phát hiện mã QR xung đột",
  above_test_thresholds: "Fingerprint V6 vượt ngưỡng",
  insufficient_evidence: "Chưa đủ bằng chứng để xác thực phiên",
  no_match: "Không căn chỉnh được ảnh với trang đã nhận diện",
  ambiguous_page: "Có nhiều trang hoặc bản sách phù hợp. Hãy dùng ảnh có vùng nội dung rộng hơn.",
  page_not_found: "Không xác định được trang từ nội dung ảnh.",
  no_candidates: "Đã tìm thấy trang, nhưng trang này chưa có ứng viên V6.",
};
