import { AlertTriangle, CheckCircle2, Info, SearchX } from "lucide-react";
import type { LeakAnalysisResponse } from "../../lib/leak-predictor";

const states = {
  none: {
    icon: SearchX,
    style: "border-gray-200 bg-neutral-50 text-neutral-700",
    title: "Ảnh không có mã canary",
    text: "Không ai được xác định trực tiếp từ ảnh; người đọc của sách được xếp theo điểm hành vi.",
  },
  consistent: {
    icon: CheckCircle2,
    style: "border-emerald-200 bg-emerald-50 text-emerald-900",
    title: "Các bằng chứng nhất quán",
    text: "Người khớp mã canary cũng là người có điểm cao nhất.",
  },
  review: {
    icon: Info,
    style: "border-amber-200 bg-amber-50 text-amber-900",
    title: "Cần xem lại",
    text: "Có người điểm cao hơn người khớp canary, chênh lệch nhỏ.",
  },
  conflict: {
    icon: AlertTriangle,
    style: "border-red-200 bg-red-50 text-red-900",
    title: "Mâu thuẫn, cần xem kỹ",
    text: "Mã trên ảnh trỏ tới một người nhưng người khác có điểm hành vi cao hơn rõ rệt.",
  },
} as const;

/**
 * Đầu kết quả điều tra: mã canary trên ảnh và điểm hành vi có cùng chỉ về một người không, và những bằng
 * chứng hệ thống chưa nhìn thấy được. Kết quả cũ trong lịch sử không có các trường này nên banner tự ẩn.
 */
export function LeakConsistencyBanner({ result }: { result: LeakAnalysisResponse }) {
  if (!result.consistency) return null;
  const state = states[result.consistency];
  const Icon = state.icon;
  const unavailable = result.unavailable_evidence ?? [];
  return (
    <div role="status" className={`rounded-xl border p-3 text-sm ${state.style}`}>
      <p className="flex items-center gap-2 font-semibold">
        <Icon className="size-4 shrink-0" aria-hidden="true" /> {state.title}
      </p>
      <p className="mt-1">{state.text}</p>
      {unavailable.length > 0 && (
        <details className="mt-2 text-xs">
          <summary className="cursor-pointer font-medium">Bằng chứng hệ thống chưa nhìn thấy ({unavailable.length})</summary>
          <ul className="mt-1 list-inside list-disc">
            {unavailable.map((item) => (
              <li key={item.kind}>{item.label}{item.reason ? `: ${item.reason}` : ""}</li>
            ))}
          </ul>
          <p className="mt-1">
            Hành vi bình thường trong trình duyệt không loại trừ việc chụp ảnh bằng thiết bị khác.
          </p>
        </details>
      )}
    </div>
  );
}
