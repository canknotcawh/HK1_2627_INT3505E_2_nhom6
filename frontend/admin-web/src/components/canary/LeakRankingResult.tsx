import { useId } from "react";
import { AlertTriangle, ShieldAlert } from "lucide-react";
import type { LeakAnalysisResponse, SuspectRankItem } from "../../lib/leak-predictor";
import { LeakConsistencyBanner } from "./LeakConsistencyBanner";
import { LeakSuspectTable } from "./LeakSuspectTable";

function formatDateTime(value: string) {
  return new Date(value).toLocaleString("vi-VN");
}

/**
 * Kết quả một lần xếp hạng: banner nhất quán, nhận định tổng hợp rồi danh sách người đọc. Dùng cho cả lần vừa chạy
 * và kết quả đã lưu trong lịch sử (khi đó không truyền onRevoke).
 */
export function LeakRankingResult({
  result,
  revokingUserId,
  onRevoke,
}: {
  result: LeakAnalysisResponse;
  revokingUserId?: string | null;
  onRevoke?: (suspect: SuspectRankItem) => void;
}) {
  const tableHeadingId = useId();
  const aboveScoreCount = result.ranked_suspects.filter((suspect) => suspect.ai_above_score).length;
  return (
    <div className="space-y-4">
      <LeakConsistencyBanner result={result} />
      <section aria-label="Nhận định tổng hợp" className="rounded-xl border border-gray-100 bg-white p-4 text-sm">
        <h3 className="flex items-center gap-2 font-semibold text-gray-800">
          <ShieldAlert className="size-4 text-[#e60023]" aria-hidden="true" />
          Nhận định tổng hợp
        </h3>
        <p className="mt-2 text-neutral-700">{result.summary}</p>
        {aboveScoreCount > 0 && (
          <p className="mt-2 inline-flex items-center gap-1.5 text-xs font-medium text-amber-900">
            <AlertTriangle className="size-3.5" aria-hidden="true" />
            {aboveScoreCount} người được AI đánh giá rủi ro cao hơn mức theo điểm: nên xem kỹ.
          </p>
        )}
        <p className="mt-2 text-xs text-neutral-500">
          {result.total_candidates_evaluated} người đọc trong phạm vi · {formatDateTime(result.window.from)} đến{" "}
          {formatDateTime(result.window.to)} · model {result.model}
        </p>
      </section>

      <div className="overflow-hidden rounded-xl border border-gray-100 bg-white">
        <h3 id={tableHeadingId} className="sr-only">
          Danh sách người đọc xếp theo điểm Re(w), kèm đánh giá AI
        </h3>
        {result.ranked_suspects.length === 0 ? (
          <p className="px-4 py-10 text-center text-sm text-neutral-500">
            Không có người dùng đã đăng nhập nào đọc sách này trong khoảng thời gian đã chọn.
          </p>
        ) : (
          <LeakSuspectTable
            suspects={result.ranked_suspects}
            bookId={result.window.book_id}
            labelledBy={tableHeadingId}
            revokingUserId={revokingUserId}
            onRevoke={onRevoke}
          />
        )}
      </div>
    </div>
  );
}
