import { useId, useState } from "react";
import { AlertTriangle, LoaderCircle, ShieldAlert, Sparkles } from "lucide-react";
import apiClient from "../../lib/api-client";
import { actionErrorMessage } from "../../lib/http-errors";
import {
  analyzeLeakPredictions,
  formatAiError,
  type LeakAnalysisResponse,
  type SuspectRankItem,
} from "../../lib/leak-predictor";
import { LeakSuspectTable } from "./LeakSuspectTable";

function formatDateTime(value: string) {
  return new Date(value).toLocaleString("vi-VN");
}

export default function AiLeakPredictorPanel({
  bookId,
  onTokensRevoked,
}: {
  bookId: string;
  onTokensRevoked?: () => void;
}) {
  const formHeadingId = useId();
  const tableHeadingId = useId();
  const daysInputId = useId();
  const topKInputId = useId();
  const scopeBookId = useId();

  const [lookbackDays, setLookbackDays] = useState("30");
  const [topK, setTopK] = useState("10");
  const [filterByBook, setFilterByBook] = useState(Boolean(bookId));
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [revokingUserId, setRevokingUserId] = useState<string | null>(null);
  const [result, setResult] = useState<LeakAnalysisResponse | null>(null);
  const aboveScoreCount = result?.ranked_suspects.filter((suspect) => suspect.ai_above_score).length ?? 0;

  const runAnalysis = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setLoading(true);
    setError(null);
    setNotice(null);

    try {
      const days = Math.max(1, Number(lookbackDays) || 30);
      const limit = Math.min(100, Math.max(1, Number(topK) || 10));
      const now = new Date();
      const from = new Date(now.getTime() - days * 24 * 60 * 60 * 1000);

      const data = await analyzeLeakPredictions({
        from: from.toISOString(),
        to: now.toISOString(),
        book_id: bookId && filterByBook ? bookId : null,
        top_k: limit,
      });
      setResult(data);
    } catch (requestError) {
      setError(formatAiError(requestError));
    } finally {
      setLoading(false);
    }
  };

  const revokeAllForUser = async (suspect: SuspectRankItem) => {
    const scopeLabel = bookId && filterByBook ? "cho sách đang lọc" : "trên toàn bộ sách";
    const confirmed = window.confirm(
      `Thu hồi toàn bộ canary token đang hoạt động của ${suspect.email} ${scopeLabel}?`,
    );
    if (!confirmed) return;

    setRevokingUserId(suspect.user_id);
    setError(null);
    setNotice(null);
    try {
      const response = await apiClient.post<{ revokedCount: number }>(
        "/admin/canary-tokens/revoke-for-user",
        {
          userId: suspect.user_id,
          ...(bookId && filterByBook ? { bookId } : {}),
        },
      );
      setNotice(
        `Đã thu hồi ${response.data.revokedCount} token đang hoạt động của ${suspect.email}.`,
      );
      onTokensRevoked?.();
    } catch (requestError) {
      setError(actionErrorMessage(requestError, "Không thu hồi được token của người dùng này."));
    } finally {
      setRevokingUserId(null);
    }
  };

  return (
    <div className="space-y-4">
      <div className="rounded-xl border border-amber-200 bg-amber-50/70 px-4 py-3 text-xs text-amber-900">
        <strong>Giao diện tạm:</strong> Hệ thống xếp hạng người đọc theo điểm Re(w) (công thức cố định, xem
        chi tiết từng khoản trong bảng). Gemini (qua <code>ai-leak-predictor</code>) chỉ đưa nhận định bên cạnh và
        không đổi thứ tự; dòng tô vàng là người AI đánh giá rủi ro cao hơn điểm.
      </div>

      <form
        onSubmit={runAnalysis}
        aria-labelledby={formHeadingId}
        className="rounded-xl border border-gray-100 bg-white p-4"
      >
        <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
          <h2 id={formHeadingId} className="flex items-center gap-2 text-sm font-semibold text-gray-800">
            <Sparkles className="size-4 text-[#e60023]" />
            Phân tích & xếp hạng nghi ngờ rò rỉ
          </h2>
          {bookId && (
            <label htmlFor={scopeBookId} className="inline-flex items-center gap-2 text-xs text-gray-700">
              <input
                id={scopeBookId}
                name="filterByBook"
                type="checkbox"
                checked={filterByBook}
                onChange={(event) => setFilterByBook(event.target.checked)}
                className="size-4 accent-[#e60023]"
              />
              Chỉ phân tích sách đang lọc
            </label>
          )}
        </div>

        <div className="flex flex-wrap items-end gap-3">
          <div className="min-w-44 flex-1">
            <label htmlFor={daysInputId} className="mb-1 block text-xs font-medium text-neutral-600">
              Cửa sổ dữ liệu
            </label>
            <select
              id={daysInputId}
              name="lookbackDays"
              value={lookbackDays}
              onChange={(event) => setLookbackDays(event.target.value)}
              className="h-10 w-full rounded-lg border border-gray-200 bg-white px-3 text-sm outline-none focus:border-[#e60023] focus:ring-2 focus:ring-[#e60023]/15"
            >
              <option value="1">24 giờ qua</option>
              <option value="7">7 ngày qua</option>
              <option value="14">14 ngày qua</option>
              <option value="30">30 ngày qua</option>
            </select>
          </div>

          <div className="w-40">
            <label htmlFor={topKInputId} className="mb-1 block text-xs font-medium text-neutral-600">
              Số ứng viên (Top K)
            </label>
            <select
              id={topKInputId}
              name="topK"
              value={topK}
              onChange={(event) => setTopK(event.target.value)}
              className="h-10 w-full rounded-lg border border-gray-200 bg-white px-3 text-sm outline-none focus:border-[#e60023] focus:ring-2 focus:ring-[#e60023]/15"
            >
              <option value="5">Top 5</option>
              <option value="10">Top 10</option>
              <option value="15">Top 15</option>
              <option value="30">Top 30</option>
            </select>
          </div>

          <button
            type="submit"
            disabled={loading}
            className="inline-flex h-10 items-center gap-2 rounded-lg bg-[#e60023] px-4 text-sm font-semibold text-white transition hover:bg-[#cc001f] disabled:opacity-50"
          >
            {loading ? <LoaderCircle className="size-4 animate-spin" /> : <Sparkles className="size-4" />}
            {loading ? "Đang phân tích…" : "Phân tích"}
          </button>
        </div>
      </form>

      {notice && (
        <p role="status" className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-800">
          {notice}
        </p>
      )}
      {error && (
        <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">
          {error}
        </p>
      )}

      {result && (
        <div className="space-y-4">
          <div
            role="status"
            className="rounded-xl border border-gray-100 bg-white p-4 text-sm"
          >
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div className="flex items-center gap-2 font-semibold text-gray-800">
                <ShieldAlert className="size-4 text-[#e60023]" />
                Tóm tắt nhận định (model: {result.model})
              </div>
              <span className="text-xs text-neutral-500">
                {result.total_candidates_evaluated} người đọc trong phạm vi ·{" "}
                {formatDateTime(result.window.from)} → {formatDateTime(result.window.to)}
              </span>
            </div>
            <p className="mt-2 text-neutral-700">{result.summary}</p>
            {aboveScoreCount > 0 && (
              <p className="mt-2 inline-flex items-center gap-1.5 text-xs font-medium text-amber-900">
                <AlertTriangle className="size-3.5" aria-hidden="true" />
                {aboveScoreCount} người được AI đánh giá rủi ro cao hơn mức theo điểm: nên xem kỹ.
              </p>
            )}
          </div>

          <div className="overflow-hidden rounded-xl border border-gray-100 bg-white">
            <h3 id={tableHeadingId} className="sr-only">
              Bảng xếp hạng người đọc theo điểm Re(w), kèm đánh giá AI
            </h3>
            {result.ranked_suspects.length === 0 ? (
              <p className="px-4 py-10 text-center text-sm text-neutral-500">
                Không có người dùng đã đăng nhập nào đọc sách trong phạm vi và khoảng thời gian đã chọn.
              </p>
            ) : (
              <LeakSuspectTable
                suspects={result.ranked_suspects}
                bookId={result.window.book_id}
                labelledBy={tableHeadingId}
                revokingUserId={revokingUserId}
                onRevoke={(suspect) => void revokeAllForUser(suspect)}
              />
            )}
          </div>
        </div>
      )}
    </div>
  );
}
