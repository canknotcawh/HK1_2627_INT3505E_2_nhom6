export type BookRef = { id: string; title: string };
export type UserRef = { id: string; email: string; fullName: string };

export type GroupSummary = {
  book: BookRef;
  user: UserRef;
  tokenCount: number;
  activeTokenCount: number;
  accessCount: number;
  distinctIpCount: number;
  lastSeenAt: string | null;
  lastIssuedAt: string | null;
};

export type TokenSummary = {
  id: string;
  tokenPrefix: string;
  book: BookRef;
  user: UserRef;
  loanId: string | null;
  purpose: "READ" | "PREVIEW";
  issuedAt: string;
  expiresAt: string;
  revokedAt: string | null;
  lastSeenAt: string | null;
  accessCount: number;
  distinctIpCount: number;
  status: "ACTIVE" | "EXPIRED" | "REVOKED";
};

export type LookupResult = {
  matched: boolean;
  matchType: string | null;
  tokens: TokenSummary[];
  signals: string[];
};

export type LocationInfo = {
  ipAddress: string | null;
  ipVersion: string | null;
  countryCode: string | null;
  country: string | null;
  region: string | null;
  city: string | null;
  latitude: number | null;
  longitude: number | null;
  timezone: string | null;
  isp: string | null;
  source: string | null;
};

export type ReadingEventRow = {
  id: number;
  occurredAt: string;
  event: "OPEN" | "CLOSE" | "RELOAD" | "SUSPICIOUS" | "PAGE_VIEW";
  detail: string | null;
  ipAddress: string | null;
};

export type AccessRow = {
  id: number;
  accessedAt: string;
  ipAddress: string | null;
  location: LocationInfo | null;
  outcome: "OK" | "EXPIRED" | "REVOKED" | "FORBIDDEN" | "NOT_FOUND";
  bytesSent: number | null;
  requestId: string | null;
};

export const PAGE_SIZE = 10;

export function formatDateTime(value: string | null) {
  return value ? new Date(value).toLocaleString("vi-VN") : "—";
}

export const statusStyles: Record<TokenSummary["status"], string> = {
  ACTIVE: "bg-emerald-50 text-emerald-700",
  EXPIRED: "bg-neutral-100 text-neutral-600",
  REVOKED: "bg-red-50 text-red-700",
};

export const outcomeStyles: Record<AccessRow["outcome"], string> = {
  OK: "text-emerald-700",
  EXPIRED: "text-neutral-500",
  REVOKED: "text-red-700",
  FORBIDDEN: "text-amber-700",
  NOT_FOUND: "text-neutral-500",
};

export const readingEventLabels: Record<ReadingEventRow["event"], string> = {
  OPEN: "Mở bản đọc",
  CLOSE: "Đóng bản đọc",
  RELOAD: "Tải lại / xin phiên mới",
  SUSPICIOUS: "Hành vi đáng ngờ",
  PAGE_VIEW: "Xem trang",
};

export const readingEventStyles: Record<ReadingEventRow["event"], string> = {
  OPEN: "bg-emerald-50 text-emerald-700",
  CLOSE: "bg-neutral-100 text-neutral-600",
  RELOAD: "bg-sky-50 text-sky-700",
  SUSPICIOUS: "bg-amber-50 text-amber-800",
  PAGE_VIEW: "bg-violet-50 text-violet-700",
};

/** Nhãn tiếng Việt cho mã lý do do trình đọc gửi lên khi bắt được thao tác tải/sao chép. */
const suspiciousReasons: Record<string, string> = {
  "right-click": "Bấm chuột phải (menu lưu ảnh/PDF)",
  "save-shortcut": "Ctrl/Cmd + S (lưu tệp)",
  "print-shortcut": "Ctrl/Cmd + P (in / lưu PDF)",
  "screenshot-key": "Phím PrintScreen",
  "copy": "Sao chép nội dung",
  "copy-shortcut": "Ctrl/Cmd + C",
  "select-all-shortcut": "Ctrl/Cmd + A",
};

export function suspiciousReason(detail: string) {
  return suspiciousReasons[detail] ?? detail;
}

export function locationLabel(location: LocationInfo | null) {
  if (!location?.ipAddress) return "—";
  if (location.source === "PENDING") return "Đang xác định…";
  if (location.source === "LOCAL") return "Mạng nội bộ / thiết bị cục bộ";
  if (location.source === "UNKNOWN") return "Không xác định được";
  const parts = [location.city, location.region, location.country].filter(Boolean);
  if (parts.length === 0) return "Không xác định được";
  if (location.source === "GEOIP_APPROX") return `${parts.join(", ")} · gần đúng theo IP máy chủ`;
  return location.countryCode ? `${parts.join(", ")} (${location.countryCode})` : parts.join(", ");
}

export const groupKey = (group: GroupSummary) => `${group.book.id}:${group.user.id}`;

export const inputClass = "h-10 w-full rounded-lg border border-gray-200 bg-white px-3 text-sm outline-none focus:border-primary focus:ring-2 focus:ring-primary/15";
