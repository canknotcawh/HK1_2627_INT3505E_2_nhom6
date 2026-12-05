import { useState } from "react";
import { Link } from "react-router-dom";
import { AlertTriangle, ChevronDown, ExternalLink, LoaderCircle, ShieldOff } from "lucide-react";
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

const barStyles: Record<RiskLevel, string> = {
  LOW: "bg-neutral-300",
  MEDIUM: "bg-amber-400",
  HIGH: "bg-orange-500",
  CRITICAL: "bg-red-600",
};

/** Cột chung của dòng tiêu đề và mọi dòng người đọc: hạng, người, điểm, mức theo điểm, AI, ghi chú, mũi tên. */
const ROW_GRID =
  "grid-cols-[2.5rem_minmax(0,1fr)_auto] lg:grid-cols-[2.5rem_minmax(0,1.3fr)_minmax(9rem,1fr)_5.5rem_6.5rem_minmax(0,1.4fr)_1.25rem]";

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

/** Bằng chứng của hệ thống: mỗi dòng một nhãn, độ mạnh và điểm; các dòng cộng lại bằng Re(w) thô. */
function EvidenceList({ suspect }: { suspect: SuspectRankItem }) {
  const evidence = suspect.evidence ?? [];
  if (evidence.length === 0) {
    return <p className="text-xs text-neutral-500">Không có hành vi đáng ngờ nào được tính.</p>;
  }
  return (
    <ul className="space-y-1.5 text-xs">
      {evidence.map((item) => (
        <li key={`${item.kind}:${item.group ?? ""}`} className="flex items-start justify-between gap-3">
          <span className="text-neutral-700">
            {item.label}
            {item.kind === "behavior" && item.count > 1 && <span className="text-neutral-500"> ×{item.count}</span>}
            <span className={`ml-1.5 rounded px-1 py-0.5 text-[10px] font-medium ${strengthStyles[item.strength]}`}>
              {strengthLabels[item.strength]}
            </span>
          </span>
          <span className="shrink-0 font-semibold text-gray-900">+{formatPoints(item.points)}</span>
        </li>
      ))}
      <li className="flex justify-between border-t border-gray-100 pt-1.5 text-neutral-500">
        <span>Re(w) thô</span>
        <span className="font-medium text-gray-700">{formatPoints(suspect.raw_score)}</span>
      </li>
    </ul>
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
    <div className="mt-3 grid gap-2.5">
      {sections.map((section) => (
        <div key={section.title}>
          <p className={`text-[11px] font-semibold ${section.style}`}>{section.title}</p>
          <ul className="mt-0.5 list-inside list-disc text-xs text-neutral-700">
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
    <details className="text-[11px]">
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

/** Mã tổ hợp thô do AI trả (vd canary_token_matched) không đọc được; chỉ giữ chuỗi viết bằng lời. */
function readableCombos(combos: string[]) {
  return combos.filter((combo) => /\s/.test(combo));
}

function SuspectRow({
  suspect,
  bookId,
  open,
  onToggle,
  revoking,
  onRevoke,
}: {
  suspect: SuspectRankItem;
  bookId: string | null;
  open: boolean;
  onToggle: () => void;
  revoking: boolean;
  onRevoke?: (suspect: SuspectRankItem) => void;
}) {
  const canaryParams = new URLSearchParams({ q: suspect.email });
  if (bookId) canaryParams.set("bookId", bookId);
  const detailId = `suspect-${suspect.user_id}`;
  const combos = readableCombos(suspect.detected_combinations);
  const score = Math.max(0, Math.min(100, suspect.deterministic_score));
  return (
    <li className={suspect.ai_above_score || suspect.conflict_flag ? "bg-amber-50/40" : ""}>
      <button
        type="button"
        aria-expanded={open}
        aria-controls={detailId}
        onClick={onToggle}
        className={`grid w-full items-center gap-x-4 gap-y-2 px-4 py-3 text-left hover:bg-neutral-50/70 ${ROW_GRID}`}
      >
        <span className="text-base font-semibold text-gray-800 lg:text-center">#{suspect.rank}</span>

        <span className="min-w-0">
          <span className="block truncate font-medium text-gray-800">{suspect.full_name}</span>
          <span className="block truncate text-xs text-neutral-500">{suspect.email}</span>
        </span>

        <span className="col-span-2 flex items-center gap-2 lg:col-span-1" title="Điểm Re(w) trên thang 0-100">
          <span className="h-2 flex-1 overflow-hidden rounded-full bg-neutral-100" aria-hidden="true">
            <span className={`block h-full rounded-full ${barStyles[suspect.score_risk_level]}`} style={{ width: `${score}%` }} />
          </span>
          <span className="w-10 shrink-0 text-right text-sm font-semibold text-gray-900 tabular-nums">{formatPoints(suspect.deterministic_score)}</span>
        </span>

        <span className="lg:block"><RiskBadge level={suspect.score_risk_level} /></span>

        <span className="flex flex-wrap items-center gap-1.5">
          {suspect.risk_level ? <RiskBadge level={suspect.risk_level} /> : <span className="text-xs text-neutral-400">Không có</span>}
          {suspect.ai_above_score && (
            <span className="inline-flex items-center text-amber-700" title="AI đánh giá rủi ro cao hơn mức theo điểm">
              <AlertTriangle className="size-3.5" aria-hidden="true" />
              <span className="sr-only">AI đánh giá cao hơn mức theo điểm</span>
            </span>
          )}
        </span>

        <span className="col-span-full flex flex-wrap gap-1 lg:col-span-1">
          {suspect.direct_match && (
            <span className="rounded-md bg-red-50 px-1.5 py-0.5 text-[11px] font-semibold text-red-700">Khớp canary</span>
          )}
          {suspect.conflict_flag && (
            <span className="inline-flex items-center gap-1 rounded-md bg-amber-100 px-1.5 py-0.5 text-[11px] font-semibold text-amber-900">
              <AlertTriangle className="size-3 shrink-0" aria-hidden="true" />
              {conflictFlagText[suspect.conflict_flag]}
            </span>
          )}
        </span>

        <ChevronDown className={`ml-auto size-4 shrink-0 text-neutral-400 transition-transform ${open ? "rotate-180" : ""}`} aria-hidden="true" />
      </button>

      {open && (
        <div id={detailId} className="grid gap-5 border-t border-gray-100 bg-white px-4 py-4 lg:pl-[4.25rem] lg:grid-cols-2">
          <section aria-label="Bằng chứng của hệ thống">
            <h4 className="mb-2 text-xs font-semibold tracking-wide text-neutral-500 uppercase">Bằng chứng hệ thống</h4>
            {suspect.evidence ? <EvidenceList suspect={suspect} /> : <ScoreBreakdown suspect={suspect} />}
          </section>

          <section aria-label="Nhận định của AI">
            <h4 className="mb-2 flex flex-wrap items-center gap-2 text-xs font-semibold tracking-wide text-neutral-500 uppercase">
              Nhận định AI
              {suspect.risk_level ? <RiskBadge level={suspect.risk_level} /> : <span className="font-normal normal-case">Không có</span>}
              {suspect.confidence !== null && (
                <abbr title={CONFIDENCE_NOTE} className="cursor-help font-normal normal-case no-underline">
                  tin cậy {Math.round(suspect.confidence * 100)}%*
                </abbr>
              )}
            </h4>
            {combos.length > 0 && (
              <ul className="mb-2 list-inside list-disc text-xs text-amber-800">
                {combos.map((combo) => <li key={combo}>{combo}</li>)}
              </ul>
            )}
            {suspect.reasoning ? <p className="text-sm text-neutral-700">{suspect.reasoning}</p>
              : <p className="text-xs text-neutral-500">AI không đưa nhận định cho người này.</p>}
            <AiNotes suspect={suspect} />
          </section>

          <div className="flex flex-wrap gap-2 lg:col-span-2">
            <Link
              to={`/admin/canary?${canaryParams.toString()}`}
              className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-2.5 py-1.5 text-xs text-gray-700 hover:bg-neutral-50"
            >
              <ExternalLink className="size-3" /> Xem trên Canary
            </Link>
            <Link
              to={`/admin/users/${suspect.user_id}`}
              className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-2.5 py-1.5 text-xs text-gray-700 hover:bg-neutral-50"
            >
              <ExternalLink className="size-3" /> Hồ sơ
            </Link>
            {onRevoke && (
              <button
                type="button"
                disabled={revoking}
                onClick={() => onRevoke(suspect)}
                className="inline-flex items-center gap-1 rounded-md border border-red-200 px-2.5 py-1.5 text-xs text-red-700 hover:bg-red-50 disabled:opacity-50"
              >
                {revoking ? <LoaderCircle className="size-3 animate-spin" /> : <ShieldOff className="size-3" />}
                Thu hồi token
              </button>
            )}
          </div>
        </div>
      )}
    </li>
  );
}

/**
 * Kết quả điều tra dạng danh sách gọn: mỗi người một dòng (hạng, tên, thanh điểm, mức rủi ro, cờ). Bấm vào dòng
 * để xem bằng chứng hệ thống cạnh nhận định AI và các thao tác. Thứ hạng và Re(w) do code tính, AI không đổi thứ tự.
 * Người khớp canary, người bị gắn cờ và hạng 1 được mở sẵn.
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
  const [toggled, setToggled] = useState<Set<string>>(new Set());
  const isOpen = (suspect: SuspectRankItem) => {
    const byDefault = suspect.rank === 1 || suspect.direct_match || suspect.conflict_flag != null;
    return toggled.has(suspect.user_id) ? !byDefault : byDefault;
  };
  const toggle = (id: string) =>
    setToggled((current) => {
      const next = new Set(current);
      if (!next.delete(id)) next.add(id);
      return next;
    });

  return (
    <div role="region" aria-labelledby={labelledBy}>
      <div
        aria-hidden="true"
        className={`hidden items-center gap-x-4 border-b border-gray-100 bg-neutral-50 px-4 py-2 text-xs font-medium tracking-wide text-neutral-500 uppercase lg:grid ${ROW_GRID}`}
      >
        <span className="text-center">Hạng</span>
        <span>Người đọc</span>
        <span>Điểm Re(w)</span>
        <span>Theo điểm</span>
        <span>Đánh giá AI</span>
        <span>Ghi chú</span>
        <span />
      </div>
      <ul className="divide-y divide-gray-100">
        {suspects.map((suspect) => (
          <SuspectRow
            key={suspect.user_id}
            suspect={suspect}
            bookId={bookId}
            open={isOpen(suspect)}
            onToggle={() => toggle(suspect.user_id)}
            revoking={revokingUserId === suspect.user_id}
            onRevoke={onRevoke}
          />
        ))}
      </ul>
      <details className="border-t border-gray-100 px-4 py-2 text-[11px] text-neutral-500">
        <summary className="cursor-pointer hover:text-neutral-800">Cách đọc danh sách</summary>
        <p className="mt-1">
          Điểm (0 đến 100) là Re(w) do hệ thống tính theo công thức cố định từ các bằng chứng; AI chỉ nhận định bên cạnh và
          không đổi thứ tự. "Khớp canary" là người mà mã trên ảnh rò trỏ tới: được liệt kê đầu danh sách và cộng điểm bằng
          chứng, nhưng điểm vẫn tính trung thực nên người khác có thể cao hơn, khi đó hai bên được gắn cờ để xem kỹ.
        </p>
        <p className="mt-1">* {CONFIDENCE_NOTE}</p>
      </details>
    </div>
  );
}
