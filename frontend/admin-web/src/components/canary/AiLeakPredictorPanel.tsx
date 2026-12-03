import { useId, useState } from "react";
import { Link } from "react-router-dom";
import { ExternalLink, LoaderCircle, ShieldAlert, ShieldOff, Sparkles } from "lucide-react";
import apiClient from "../../lib/api-client";
import { actionErrorMessage } from "../../lib/http-errors";
import {
  analyzeLeakPredictions,
  formatAiError,
  type LeakAnalysisResponse,
  type RecommendedAction,
  type RiskLevel,
  type SuspectRankItem,
} from "../../lib/leak-predictor";

const riskStyles: Record<RiskLevel, string> = {
  LOW: "bg-neutral-100 text-neutral-700",
  MEDIUM: "bg-amber-50 text-amber-800",
  HIGH: "bg-orange-50 text-orange-800",
  CRITICAL: "bg-red-50 text-red-700",
};

const actionStyles: Record<RecommendedAction, string> = {
  MONITOR: "bg-neutral-100 text-neutral-700",
  WARN: "bg-amber-50 text-amber-800",
  REVOKE_TOKENS: "bg-orange-50 text-orange-800",
  SUSPEND_USER: "bg-red-50 text-red-700",
};

const actionLabels: Record<RecommendedAction, string> = {
  MONITOR: "Theo dõi thêm",
  WARN: "Cảnh báo",
  REVOKE_TOKENS: "Thu hồi token",
  SUSPEND_USER: "Khóa tài khoản",
};

const groupLabels: Record<string, string> = {
  "right-click": "Chuột phải",
  save: "Lưu (Ctrl+S)",
  print: "In / Lưu PDF",
  screenshot: "Chụp màn hình",
  "select-all": "Chọn tất cả",
  copy: "Sao chép",
  devtools: "DevTools",
  "watermark-tamper": "Gỡ watermark",
};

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

  const [lookbackDays, setLookbackDays] = useState("7");
  const [topK, setTopK] = useState("15");
  const [filterByBook, setFilterByBook] = useState(Boolean(bookId));
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);
  const [revokingUserId, setRevokingUserId] = useState<string | null>(null);
  const [result, setResult] = useState<LeakAnalysisResponse | null>(null);

  const runAnalysis = async (event: React.FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setLoading(true);
    setError(null);
    setNotice(null);

    try {
      const days = Math.max(1, Number(lookbackDays) || 7);
      const limit = Math.min(100, Math.max(1, Number(topK) || 15));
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
        <strong>Giao diện tạm:</strong> Gọi microservice <code>ai-leak-predictor</code> qua
        backend LMS (<code>/api/v1/admin/leak-predictions</code>) để chấm điểm{" "}
        <code>risk_score</code> và xếp hạng bằng Gemini (model chính, tự chuyển sang model dự
        phòng khi quá tải; model thực sự trả lời hiện ở phần tóm tắt).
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
                Đánh giá {result.total_candidates_evaluated} người dùng khả nghi ·{" "}
                {formatDateTime(result.window.from)} → {formatDateTime(result.window.to)}
              </span>
            </div>
            <p className="mt-2 text-neutral-700">{result.summary}</p>
          </div>

          <div className="overflow-hidden rounded-xl border border-gray-100 bg-white">
            <h3 id={tableHeadingId} className="sr-only">
              Bảng xếp hạng người dùng có nguy cơ rò rỉ
            </h3>
            {result.ranked_suspects.length === 0 ? (
              <p className="px-4 py-10 text-center text-sm text-neutral-500">
                Không có người dùng xác thực nào phát sinh hành vi khả nghi trong khoảng thời gian đã chọn.
              </p>
            ) : (
              <div
                tabIndex={0}
                role="region"
                aria-labelledby={tableHeadingId}
                className="overflow-x-auto"
              >
                <table className="w-full min-w-[820px] text-left text-sm">
                  <thead className="bg-neutral-50 text-xs uppercase tracking-wide text-neutral-500">
                    <tr>
                      <th scope="col" className="px-3 py-3 font-medium">Hạng</th>
                      <th scope="col" className="px-3 py-3 font-medium">Người dùng</th>
                      <th scope="col" className="px-3 py-3 font-medium">Rủi ro AI</th>
                      <th scope="col" className="px-3 py-3 font-medium">Điểm risk_score</th>
                      <th scope="col" className="px-3 py-3 font-medium">Hành vi & Lý giải</th>
                      <th scope="col" className="px-3 py-3 text-right font-medium">Khuyến nghị</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-gray-100">
                    {result.ranked_suspects.map((suspect) => (
                      <tr key={suspect.user_id} className="align-top hover:bg-neutral-50/70">
                        <th scope="row" className="px-3 py-3 font-semibold text-gray-800">
                          #{suspect.rank}
                        </th>
                        <td className="px-3 py-3">
                          <div className="font-medium text-gray-800">{suspect.full_name}</div>
                          <div className="text-xs text-neutral-500">{suspect.email}</div>
                          <span className="mt-1 inline-block rounded bg-neutral-100 px-1.5 py-0.5 text-[10px] font-medium text-neutral-600">
                            {suspect.user_status}
                          </span>
                        </td>
                        <td className="px-3 py-3 whitespace-nowrap">
                          <span
                            className={`inline-block rounded-full px-2 py-0.5 text-xs font-semibold ${riskStyles[suspect.risk_level]}`}
                          >
                            {suspect.risk_level}
                          </span>
                          <div className="mt-1 text-xs text-neutral-500">
                            Độ tin cậy: {Math.round(suspect.confidence * 100)}%
                          </div>
                        </td>
                        <td className="px-3 py-3 text-xs text-neutral-700 whitespace-nowrap">
                          <div>
                            Tổng: <strong className="text-gray-900">{suspect.deterministic_score}</strong>
                          </div>
                          <div>Phiên cao nhất: {suspect.max_session_score}</div>
                          <div className="text-neutral-500">
                            {suspect.suspicious_session_count} phiên khả nghi
                          </div>
                        </td>
                        <td className="px-3 py-3 text-xs">
                          <div className="flex flex-wrap gap-1">
                            {Object.entries(suspect.breakdown).map(([group, val]) => (
                              <span
                                key={group}
                                className="rounded-md bg-neutral-100 px-2 py-0.5 text-[11px] text-neutral-700"
                              >
                                {groupLabels[group] ?? group}: {val}
                              </span>
                            ))}
                          </div>
                          {suspect.detected_combinations.length > 0 && (
                            <ul className="mt-1.5 list-inside list-disc text-amber-800">
                              {suspect.detected_combinations.map((combo) => (
                                <li key={combo}>{combo}</li>
                              ))}
                            </ul>
                          )}
                          <p className="mt-1.5 text-neutral-700">{suspect.reasoning}</p>
                        </td>
                        <td className="px-3 py-3 text-right">
                          <div className="flex flex-col items-end gap-2">
                            <span
                              className={`inline-block rounded-full px-2 py-0.5 text-[11px] font-medium ${actionStyles[suspect.recommended_action]}`}
                            >
                              {actionLabels[suspect.recommended_action]}
                            </span>
                            <div className="flex items-center gap-1.5">
                              <Link
                                to={`/admin/users/${suspect.user_id}`}
                                className="inline-flex items-center gap-1 rounded-md border border-gray-200 px-2 py-1 text-xs text-gray-700 hover:bg-neutral-50"
                              >
                                <ExternalLink className="size-3" /> Hồ sơ
                              </Link>
                              <button
                                type="button"
                                disabled={revokingUserId === suspect.user_id}
                                onClick={() => void revokeAllForUser(suspect)}
                                className="inline-flex items-center gap-1 rounded-md border border-red-200 px-2 py-1 text-xs text-red-700 hover:bg-red-50 disabled:opacity-50"
                              >
                                {revokingUserId === suspect.user_id ? (
                                  <LoaderCircle className="size-3 animate-spin" />
                                ) : (
                                  <ShieldOff className="size-3" />
                                )}
                                Thu hồi token
                              </button>
                            </div>
                          </div>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
