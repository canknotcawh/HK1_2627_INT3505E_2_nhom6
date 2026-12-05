import { useId, useState } from "react";
import { LoaderCircle, Sparkles } from "lucide-react";
import apiClient from "../../lib/api-client";
import { actionErrorMessage } from "../../lib/http-errors";
import {
  analyzeLeakPredictions,
  formatAiError,
  type LeakAnalysisResponse,
  type SuspectRankItem,
} from "../../lib/leak-predictor";
import { LeakRankingResult } from "./LeakRankingResult";

const fieldClass =
  "h-10 w-full rounded-lg border border-gray-200 bg-white px-3 text-sm outline-none focus:border-primary focus:ring-2 focus:ring-primary/15";

/**
 * Xếp hạng nghi vấn cho một cuốn sách lấy từ kết quả truy vết. Khi ảnh rò đọc được canary token, người đọc của token được cộng bằng chứng "khớp canary" và liệt kê đầu bảng; mọi người vẫn có điểm Re(w) trung thực, người điểm cao hơn được gắn cờ
 */
export default function AiLeakPredictorPanel({
  bookId,
  directMatchTokenId,
  initialPageNumber,
  onResult,
}: {
  bookId: string;
  directMatchTokenId?: string | null;
  initialPageNumber?: number | null;
  /** Báo cho trang cha khi đã có kết quả xếp hạng, để thanh bước chuyển sang bước "Xử lý". */
  onResult?: (hasResult: boolean) => void;
}) {
  const daysInputId = useId();
  const topKInputId = useId();
  const pageInputId = useId();
  const capturedInputId = useId();

  const [lookbackDays, setLookbackDays] = useState("30");
  const [topK, setTopK] = useState("10");
  const [pageNumber, setPageNumber] = useState(initialPageNumber ? String(initialPageNumber) : "");
  const [capturedAt, setCapturedAt] = useState("");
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
      const days = Math.max(1, Number(lookbackDays) || 30);
      const limit = Math.min(100, Math.max(1, Number(topK) || 10));
      const now = new Date();
      const page = Number(pageNumber);
      const captured = capturedAt ? new Date(capturedAt) : null;
      const from = new Date(now.getTime() - days * 24 * 60 * 60 * 1000);

      const data = await analyzeLeakPredictions({
        from: from.toISOString(),
        to: now.toISOString(),
        book_id: bookId,
        top_k: limit,
        ...(directMatchTokenId ? { direct_match_token_id: directMatchTokenId } : {}),
        ...(Number.isInteger(page) && page >= 1 ? { page_number: page } : {}),
        ...(captured && !Number.isNaN(captured.getTime()) ? { captured_at: captured.toISOString() } : {}),
      });
      setResult(data);
      onResult?.(true);
    } catch (requestError) {
      setError(formatAiError(requestError));
    } finally {
      setLoading(false);
    }
  };

  const revokeAllForUser = async (suspect: SuspectRankItem) => {
    const confirmed = window.confirm(
      `Thu hồi toàn bộ canary token đang hoạt động của ${suspect.email} cho sách này?`,
    );
    if (!confirmed) return;

    setRevokingUserId(suspect.user_id);
    setError(null);
    setNotice(null);
    try {
      const response = await apiClient.post<{ revokedCount: number }>(
        "/admin/canary-tokens/revoke-for-user",
        { userId: suspect.user_id, bookId },
      );
      setNotice(
        `Đã thu hồi ${response.data.revokedCount} token đang hoạt động của ${suspect.email}.`,
      );
    } catch (requestError) {
      setError(actionErrorMessage(requestError, "Không thu hồi được token của người dùng này."));
    } finally {
      setRevokingUserId(null);
    }
  };

  return (
    <div className="space-y-4">
      <form onSubmit={runAnalysis} aria-label="Xếp hạng nghi vấn" className="space-y-3">
        <div className="flex flex-wrap items-end gap-x-6 gap-y-3">
          <fieldset className="flex flex-wrap items-end gap-3">
            <legend className="mb-1.5 text-xs font-semibold tracking-wide text-neutral-500 uppercase">Phạm vi dữ liệu</legend>
            <div className="w-44">
              <label htmlFor={daysInputId} className="mb-1 block text-xs font-medium text-neutral-600">Cửa sổ dữ liệu</label>
              <select
                id={daysInputId}
                name="lookbackDays"
                value={lookbackDays}
                onChange={(event) => setLookbackDays(event.target.value)}
                className={fieldClass}
              >
                <option value="1">24 giờ qua</option>
                <option value="7">7 ngày qua</option>
                <option value="14">14 ngày qua</option>
                <option value="30">30 ngày qua</option>
              </select>
            </div>
            <div className="w-32">
              <label htmlFor={topKInputId} className="mb-1 block text-xs font-medium text-neutral-600">Số ứng viên</label>
              <select
                id={topKInputId}
                name="topK"
                value={topK}
                onChange={(event) => setTopK(event.target.value)}
                className={fieldClass}
              >
                <option value="5">Top 5</option>
                <option value="10">Top 10</option>
                <option value="15">Top 15</option>
                <option value="30">Top 30</option>
              </select>
            </div>
          </fieldset>

          <fieldset className="flex flex-wrap items-end gap-3">
            <legend className="mb-1.5 text-xs font-semibold tracking-wide text-neutral-500 uppercase">
              Thông tin từ ảnh rò <span className="font-normal normal-case">(không bắt buộc)</span>
            </legend>
            <div className="w-32">
              <label htmlFor={pageInputId} className="mb-1 block text-xs font-medium text-neutral-600">Trang trong ảnh</label>
              <input
                id={pageInputId}
                name="pageNumber"
                type="number"
                min={1}
                max={100000}
                inputMode="numeric"
                placeholder="VD: 3"
                value={pageNumber}
                onChange={(event) => setPageNumber(event.target.value)}
                className={fieldClass}
              />
            </div>
            <div className="w-56">
              <label htmlFor={capturedInputId} className="mb-1 block text-xs font-medium text-neutral-600">Thời điểm chụp ảnh</label>
              <input
                id={capturedInputId}
                name="capturedAt"
                type="datetime-local"
                value={capturedAt}
                onChange={(event) => setCapturedAt(event.target.value)}
                className={fieldClass}
              />
            </div>
          </fieldset>

          <button
            type="submit"
            disabled={loading}
            className="inline-flex h-10 items-center gap-2 rounded-lg bg-primary px-4 text-sm font-semibold text-white transition hover:bg-primary/90 disabled:opacity-50"
          >
            {loading ? <LoaderCircle className="size-4 animate-spin" /> : <Sparkles className="size-4" />}
            {loading ? "Đang xếp hạng…" : "Xếp hạng nghi vấn"}
          </button>
        </div>
        <p className="text-xs text-neutral-500">
          Có trang và thời điểm chụp thì hệ thống kiểm tra thêm ai đã xem đúng trang đó và ai đọc gần lúc chụp; để trống thì hai bằng chứng này không được tính.
        </p>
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

      {result && <LeakRankingResult result={result} revokingUserId={revokingUserId} onRevoke={(suspect) => void revokeAllForUser(suspect)} />}
    </div>
  );
}
