import { Link } from "react-router-dom";
import { AlertTriangle, ExternalLink, LoaderCircle, ShieldOff } from "lucide-react";
import type { ConflictFlag, EvidenceStrength, RiskLevel, SuspectRankItem } from "../../lib/leak-predictor";

const riskStyles: Record<RiskLevel, string> = {
  LOW: "bg-neutral-100 text-neutral-700",
  MEDIUM: "bg-amber-50 text-amber-800",
  HIGH: "bg-orange-50 text-orange-800",
  CRITICAL: "bg-red-50 text-red-700",
};

const riskLabels: Record<RiskLevel, string> = {
  LOW: "Thấp",
  MEDIUM: "Trung bình",
  HIGH: "Cao",
  CRITICAL: "Rất cao",
};

const itemLabels: Record<string, string> = {
  "watermark-tamper": "Gỡ watermark",
  screenshot: "Chụp màn hình",
  devtools: "Mở DevTools",
  print: "In / Lưu PDF",
  copy: "Sao chép",
  "select-all": "Chọn tất cả",
  save: "Lưu trang / xem nguồn",
  "devtools-shortcut": "Phím DevTools",
  "right-click": "Chuột phải",
  blur: "Rời cửa sổ",
  "multi-ip": "Đọc từ ≥3 IP",
  "canary-match": "Mã trên ảnh khớp phiên đọc",
  "viewed-page": "Đã xem đúng trang trong ảnh",
  "near-capture-time": "Đọc gần lúc chụp ảnh",
  "dense-paging": "Lướt dồn nhiều trang",
};

const strengthLabels: Record<EvidenceStrength, string> = {
  very_strong: "Rất mạnh",
  strong: "Mạnh",
  medium: "Trung bình",
  weak: "Yếu",
};

const strengthStyles: Record<EvidenceStrength, string> = {
  very_strong: "bg-red-50 text-red-700",
  strong: "bg-orange-50 text-orange-700",
  medium: "bg-amber-50 text-amber-800",
  weak: "bg-neutral-100 text-neutral-600",
};

const conflictFlagText: Record<ConflictFlag, string> = {
  outscored_by_others: "Khớp canary nhưng có người điểm cao hơn",
  outscores_canary: "Điểm cao hơn người khớp canary",
};

const CONFIDENCE_NOTE = "Độ tin cậy do AI tự đánh giá, chưa được hiệu chuẩn: không phải xác suất người này làm rò rỉ.";

function formatPoints(value: number) {
  return Number.isInteger(value) ? String(value) : value.toLocaleString("vi-VN", { maximumFractionDigits: 2 });
}

function RiskBadge({ level }: { level: RiskLevel }) {
  return (
    <span className={`inline-block rounded-full px-2 py-0.5 text-xs font-semibold ${riskStyles[level]}`}>
      {riskLabels[level]}
    </span>
  );
}

/** Bằng chứng có nhãn và độ mạnh của một người; điểm các dòng cộng lại bằng Re(w) thô. */
function EvidenceList({ suspect }: { suspect: SuspectRankItem }) {
  const evidence = suspect.evidence ?? [];
  if (evidence.length === 0) {
    return <p className="mt-1 text-[11px] text-neutral-500">Chưa có bằng chứng nào được tính.</p>;
  }
  return (
    <details className="mt-1.5 text-[11px]" open={suspect.direct_match || suspect.conflict_flag != null}>
      <summary className="cursor-pointer text-neutral-600 hover:text-neutral-900">
        Bằng chứng ({evidence.length}) · Re(w) thô {formatPoints(suspect.raw_score)}
      </summary>
      <ul className="mt-1 space-y-1">
        {evidence.map((item) => (
          <li key={`${item.kind}:${item.group ?? ""}`} className="flex items-start justify-between gap-2">
            <span className="text-neutral-700">
              {item.label}
              {item.kind === "behavior" && item.count > 1 && <span className="text-neutral-500"> ×{item.count}</span>}
              <span className={`ml-1.5 rounded px-1 py-0.5 text-[10px] font-medium ${strengthStyles[item.strength]}`}>
                {strengthLabels[item.strength]}
              </span>
            </span>
            <span className="shrink-0 font-medium text-gray-900">+{formatPoints(item.points)}</span>
          </li>
        ))}
      </ul>
    </details>
  );
}

/** Nhận định của AI chia theo bằng chứng ủng hộ, bằng chứng thiếu, mâu thuẫn và việc nên kiểm tra tiếp. */
function AiNotes({ suspect }: { suspect: SuspectRankItem }) {
  const sections: { title: string; items: string[]; style: string }[] = [
    { title: "Mâu thuẫn", items: suspect.conflicts ?? [], style: "text-red-700" },
    { title: "Ủng hộ nghi vấn", items: suspect.supporting_evidence ?? [], style: "text-neutral-800" },
    { title: "Còn thiếu", items: suspect.missing_evidence ?? [], style: "text-amber-800" },
    { title: "Nên kiểm tra", items: suspect.suggested_checks ?? [], style: "text-sky-800" },
  ].filter((section) => section.items.length > 0);
  if (sections.length === 0) return null;
  return (
    <div className="mt-2 grid gap-1.5">
      {sections.map((section) => (
        <div key={section.title}>
          <p className={`text-[11px] font-semibold ${section.style}`}>{section.title}</p>
          <ul className="list-inside list-disc text-neutral-700">
            {section.items.map((item) => <li key={item}>{item}</li>)}
          </ul>
        </div>
      ))}
    </div>
  );
}

/** Từng khoản của Re(w): số lần thực tế, số lần được tính sau trần, hệ số và điểm. */
function ScoreBreakdown({ suspect }: { suspect: SuspectRankItem }) {
  const actions = Object.entries(suspect.breakdown).sort(([, a], [, b]) => b - a);
  const context = Object.entries(suspect.context_points);
  if (actions.length === 0 && context.length === 0) {
    return <p className="mt-1 text-[11px] text-neutral-500">Không có hành vi đáng ngờ.</p>;
  }
  return (
    <details className="mt-1.5 text-[11px]">
      <summary className="cursor-pointer text-neutral-600 hover:text-neutral-900">
        Chi tiết điểm (Re(w) thô {formatPoints(suspect.raw_score)})
      </summary>
      <table className="mt-1 w-full text-left">
        <thead className="text-neutral-500">
          <tr>
            <th scope="col" className="py-0.5 pr-2 font-medium">Khoản</th>
            <th scope="col" className="py-0.5 pr-2 font-medium">Số lần</th>
            <th scope="col" className="py-0.5 text-right font-medium">Điểm</th>
          </tr>
        </thead>
        <tbody>
          {actions.map(([group, points]) => {
            const raw = suspect.raw_counts[group] ?? 0;
            const capped = suspect.capped_counts[group] ?? raw;
            const weight = capped > 0 ? points / capped : 0;
            return (
              <tr key={group}>
                <th scope="row" className="py-0.5 pr-2 font-normal text-neutral-700">{itemLabels[group] ?? group}</th>
                <td className="py-0.5 pr-2 text-neutral-600">
                  {raw > capped ? `${raw} (tính ${capped})` : raw} × {formatPoints(weight)}
                </td>
                <td className="py-0.5 text-right font-medium text-gray-900">{formatPoints(points)}</td>
              </tr>
            );
          })}
          {context.map(([item, points]) => (
            <tr key={item}>
              <th scope="row" className="py-0.5 pr-2 font-normal text-neutral-700">{itemLabels[item] ?? item}</th>
              <td className="py-0.5 pr-2 text-neutral-600">Ngữ cảnh</td>
              <td className="py-0.5 text-right font-medium text-gray-900">+{formatPoints(points)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </details>
  );
}

/**
 * Bảng kết quả điều tra: thứ hạng và Re(w) do code tính, đánh giá AI đặt cạnh để người điều tra
 * thấy chỗ lệch. AI không đổi được thứ tự.
 */
export function LeakSuspectTable({
  suspects,
  bookId,
  labelledBy,
  revokingUserId,
  onRevoke,
}: {
  suspects: SuspectRankItem[];
  bookId: string | null;
  labelledBy: string;
  revokingUserId?: string | null;
  /** Bỏ trống thì bảng chỉ để xem (ví dụ kết quả cũ trong lịch sử): không có nút thu hồi. */
  onRevoke?: (suspect: SuspectRankItem) => void;
}) {
  return (
    <div tabIndex={0} role="region" aria-labelledby={labelledBy} className="overflow-x-auto">
      <table className="w-full min-w-[960px] text-left text-sm">
        <thead className="bg-neutral-50 text-xs uppercase tracking-wide text-neutral-500">
          <tr>
            <th scope="col" className="px-3 py-3 font-medium">Hạng</th>
            <th scope="col" className="px-3 py-3 font-medium">Người dùng</th>
            <th scope="col" className="px-3 py-3 font-medium">Điểm Re(w) và bằng chứng</th>
            <th scope="col" className="px-3 py-3 font-medium">Đánh giá AI</th>
            <th scope="col" className="px-3 py-3 font-medium">
              <abbr title={CONFIDENCE_NOTE} className="cursor-help no-underline">Tin cậy*</abbr>
            </th>
            <th scope="col" className="px-3 py-3 font-medium">Lý do</th>
            <th scope="col" className="px-3 py-3 text-right font-medium">Thao tác</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-gray-100">
          {suspects.map((suspect) => {
            const canaryParams = new URLSearchParams({ q: suspect.email });
            if (bookId) canaryParams.set("bookId", bookId);
            return (
              <tr
                key={suspect.user_id}
                className={`align-top hover:bg-neutral-50/70 ${suspect.ai_above_score ? "bg-amber-50/40" : ""}`}
              >
                <th scope="row" className="px-3 py-3 font-semibold text-gray-800">
                  #{suspect.rank}
                  {suspect.direct_match && (
                    <span className="mt-1 block w-max rounded-md bg-red-50 px-1.5 py-0.5 text-[10px] font-semibold text-red-700">
                      Khớp canary
                    </span>
                  )}
                  {suspect.conflict_flag && (
                    <span className="mt-1 flex w-36 items-start gap-1 rounded-md bg-amber-100 px-1.5 py-0.5 text-[10px] font-semibold text-amber-900">
                      <AlertTriangle className="mt-px size-3 shrink-0" aria-hidden="true" />
                      {conflictFlagText[suspect.conflict_flag]}
                    </span>
                  )}
                </th>
                <td className="px-3 py-3">
                  <div className="font-medium text-gray-800">{suspect.full_name}</div>
                  <div className="text-xs text-neutral-500">{suspect.email}</div>
                  <span className="mt-1 inline-block rounded bg-neutral-100 px-1.5 py-0.5 text-[10px] font-medium text-neutral-600">
                    {suspect.user_status}
                  </span>
                </td>
                <td className="w-56 px-3 py-3 text-xs text-neutral-700">
                  <div className="flex items-center gap-2">
                    <span className="text-base font-semibold text-gray-900">{formatPoints(suspect.deterministic_score)}</span>
                    <span className="text-neutral-500">/100</span>
                    <RiskBadge level={suspect.score_risk_level} />
                  </div>
                  {suspect.evidence ? <EvidenceList suspect={suspect} /> : <ScoreBreakdown suspect={suspect} />}
                </td>
                <td className="px-3 py-3 whitespace-nowrap">
                  {suspect.risk_level ? <RiskBadge level={suspect.risk_level} /> : (
                    <span className="text-xs text-neutral-500">Không có</span>
                  )}
                  {suspect.ai_above_score && (
                    <div className="mt-1.5 inline-flex items-center gap-1 rounded-md bg-amber-100 px-1.5 py-0.5 text-[11px] font-medium text-amber-900">
                      <AlertTriangle className="size-3" aria-hidden="true" /> AI cho cao hơn điểm
                    </div>
                  )}
                </td>
                <td className="px-3 py-3 text-xs whitespace-nowrap text-neutral-700">
                  {suspect.confidence === null ? "—" : `${Math.round(suspect.confidence * 100)}%`}
                </td>
                <td className="px-3 py-3 text-xs">
                  {suspect.detected_combinations.length > 0 && (
                    <ul className="mb-1.5 list-inside list-disc text-amber-800">
                      {suspect.detected_combinations.map((combo) => <li key={combo}>{combo}</li>)}
                    </ul>
                  )}
                  <p className="text-neutral-700">{suspect.reasoning}</p>
                  <AiNotes suspect={suspect} />
                </td>
                <td className="px-3 py-3 text-right">
                  <div className="flex flex-col items-end gap-1.5">
                    <Link
                      to={`/admin/canary?${canaryParams.toString()}`}
                      className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-2 py-1 text-xs text-gray-700 hover:bg-neutral-50"
                    >
                      <ExternalLink className="size-3" /> Xem trên Canary
                    </Link>
                    <Link
                      to={`/admin/users/${suspect.user_id}`}
                      className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-2 py-1 text-xs text-gray-700 hover:bg-neutral-50"
                    >
                      <ExternalLink className="size-3" /> Hồ sơ
                    </Link>
                    {onRevoke && <button
                      type="button"
                      disabled={revokingUserId === suspect.user_id}
                      onClick={() => onRevoke(suspect)}
                      className="inline-flex items-center gap-1 rounded-md border border-red-200 px-2 py-1 text-xs text-red-700 hover:bg-red-50 disabled:opacity-50"
                    >
                      {revokingUserId === suspect.user_id
                        ? <LoaderCircle className="size-3 animate-spin" />
                        : <ShieldOff className="size-3" />}
                      Thu hồi token
                    </button>}
                  </div>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
      <p className="border-t border-gray-100 px-3 py-2 text-[11px] text-neutral-500">
        Điểm Re(w) do hệ thống tính theo công thức cố định từ các bằng chứng; AI chỉ nhận định bên cạnh và không đổi thứ tự.
        Dòng "Khớp canary" là người mà mã trên ảnh rò trỏ tới: được liệt kê đầu bảng và cộng điểm bằng chứng, nhưng điểm
        vẫn tính trung thực nên người khác có thể cao hơn, khi đó hai bên được gắn cờ để xem kỹ.
        * {CONFIDENCE_NOTE}
      </p>
    </div>
  );
}
