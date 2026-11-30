import { useEffect, useState } from "react";
import apiClient from "../lib/api-client";

type Selection = { bookId: string; pdfVersion: string; pageNumber: number };
type Page = Selection & { title: string };
type Preview = {
  sessionId: string;
  selection: Selection;
  embeddingConfig: string;
  amplitude: number;
};
type Result = {
  status: string;
  top1?: string;
  scores?: Record<string, number | null>;
  z?: Record<string, number>;
  topZMargin?: number | null;
  elapsedMs: number;
};

const endpoint = "/admin/dev-v6";
const control = "rounded-md border border-gray-300 bg-white px-3 py-2 text-sm";
const action = "rounded-md bg-[#e60023] px-3 py-2 text-sm font-medium text-white disabled:opacity-50";
const statusText: Record<string, string> = {
  above_test_thresholds: "Vượt ngưỡng thử nghiệm",
  insufficient_evidence: "Chưa đủ bằng chứng",
  no_match: "Không căn chỉnh được trang",
};

function number(value: number | null | undefined, digits: number) {
  return value == null ? "—" : value.toFixed(digits);
}

function captureType(file: File | undefined) {
  if (!file) return undefined;
  if (file.type === "image/png" || file.type === "image/jpeg") return file.type;
  if (file.type && file.type !== "application/octet-stream") return undefined;
  if (/\.png$/i.test(file.name)) return "image/png";
  if (/\.jpe?g$/i.test(file.name)) return "image/jpeg";
}

function PreviewCard({ preview, topMatch }: { preview: Preview; topMatch: boolean }) {
  const [url, setUrl] = useState<string>();
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    const abort = new AbortController();
    let objectUrl: string | undefined;
    apiClient.get<Blob>(endpoint + "/previews/" + preview.sessionId, {
      params: preview.selection, responseType: "blob", signal: abort.signal,
    }).then(({ data }) => {
      if (abort.signal.aborted) return;
      objectUrl = URL.createObjectURL(data);
      setUrl(objectUrl);
    }).catch(() => {
      if (!abort.signal.aborted) setFailed(true);
    });
    return () => {
      abort.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
  }, [preview]);

  return (
    <article className={`min-w-0 space-y-2 rounded-lg border p-3 ${topMatch ? "border-red-300 bg-red-50" : "border-gray-200"}`}>
      <h3 className="break-all text-sm font-semibold">
        Session {preview.sessionId}{topMatch && <span className="ml-2 text-red-700">Top-1</span>}
      </h3>
      {url ? <>
        <a href={url} target="_blank" rel="noreferrer" className="text-sm font-semibold text-red-700 underline">
          Mở ảnh preview kích thước gốc
        </a>
        <img src={url} alt={`Preview V6 session ${preview.sessionId}`}
          className="max-h-[70vh] w-full rounded border border-gray-200 bg-white object-contain" />
      </> : <p className="text-sm text-gray-600" role={failed ? "alert" : "status"}>
        {failed ? "Không mở được preview. Bỏ chọn session rồi chọn lại để thử lại." : "Đang tải preview…"}
      </p>}
      <p className="break-all text-xs text-gray-600">
        Book ID {preview.selection.bookId} · trang {preview.selection.pageNumber}
        {" · "}{preview.embeddingConfig} · biên độ {number(preview.amplitude, 4)}
      </p>
    </article>
  );
}

export default function DevV6Page() {
  const [pages, setPages] = useState<Page[]>([]);
  const [index, setIndex] = useState("");
  const [previews, setPreviews] = useState<Preview[]>([]);
  const [openSessions, setOpenSessions] = useState<string[]>([]);
  const [capture, setCapture] = useState<File>();
  const [result, setResult] = useState<Result>();
  const [issueCount, setIssueCount] = useState(3);
  const [batchIssued, setBatchIssued] = useState<number>();
  const [busy, setBusy] = useState(false);
  const [loadingPreviews, setLoadingPreviews] = useState(false);
  const [error, setError] = useState("");
  const page = index === "" ? undefined : pages[Number(index)];
  const mediaType = captureType(capture);

  useEffect(() => {
    const abort = new AbortController();
    apiClient.get<Page[]>(endpoint + "/pages", { signal: abort.signal })
      .then(({ data }) => setPages(data))
      .catch(() => { if (!abort.signal.aborted) setError("Không tải được Dev V6. Kiểm tra backend đang chạy profile dev."); });
    return () => abort.abort();
  }, []);

  useEffect(() => {
    if (!page) return;
    const abort = new AbortController();
    const { bookId, pdfVersion, pageNumber } = page;
    apiClient.get<Preview[]>(endpoint + "/previews", {
      params: { bookId, pdfVersion, pageNumber }, signal: abort.signal,
    }).then(({ data }) => setPreviews(data))
      .catch(() => { if (!abort.signal.aborted) setError("Không tải được danh sách preview."); })
      .finally(() => { if (!abort.signal.aborted) setLoadingPreviews(false); });
    return () => abort.abort();
  }, [page]);

  function setPreviewOpen(session: string, open: boolean) {
    setOpenSessions((previous) => open
      ? previous.includes(session) ? previous : [...previous, session]
      : previous.filter((id) => id !== session));
  }

  async function perform(task: () => Promise<void>, fallback: string) {
    setBusy(true);
    setError("");
    try {
      await task();
    } catch (failure) {
      const response = (failure as { response?: { data?: { detail?: string; message?: string } } }).response?.data;
      setError(response?.detail || response?.message || fallback);
    } finally {
      setBusy(false);
    }
  }

  const winner = result?.top1;
  const stats = result ? [
    ["Top-1 Session ID", winner || "—"],
    ["Cosine", number(winner ? result.scores?.[winner] : null, 6)],
    ["Z-score", number(winner ? result.z?.[winner] : null, 2)],
    ["Z-margin", number(result.topZMargin, 2)],
    ["Thời gian", `${number(result.elapsedMs / 1000, 2)} s`],
    ["Trạng thái xác thực", statusText[result.status] || result.status],
  ] : [];

  return (
    <div className="mx-auto max-w-6xl space-y-5 py-3">
      <p className="max-w-3xl text-sm text-gray-600">
        Chọn trang, nhập số session muốn phát hành để tạo nhiều ứng viên cùng trang, rồi đánh dấu các session muốn mở cạnh nhau. Ghi lại mã của preview bạn chụp để đối chiếu.
        Khi tải ảnh JPEG hoặc PNG lên, Decoder chấm toàn bộ session đã phát hành cho trang đang chọn bằng fingerprint DCT.
      </p>
      {error && <p role="alert" className="rounded-md bg-red-50 p-3 text-sm text-red-800">{error}</p>}
      <section className="space-y-4 rounded-lg border border-gray-200 bg-white p-4">
        <h2 className="font-semibold text-gray-900">Phát hành preview V6</h2>
        <div className="flex flex-wrap items-end gap-3">
          <label className="grid min-w-0 gap-1 text-sm font-medium">
            Trang sách và phiên bản PDF
            <select value={index} className={control + " max-w-full"} disabled={busy} onChange={(event) => {
              setIndex(event.target.value);
              setLoadingPreviews(event.target.value !== "");
              setPreviews([]);
              setOpenSessions([]);
              setResult(undefined);
              setBatchIssued(undefined);
              setError("");
            }}>
              <option value="">Chọn trang</option>
              {pages.map((option, position) => <option value={position}
                key={`${option.bookId}/${option.pdfVersion}/${option.pageNumber}`}>
                {option.title} · trang {option.pageNumber} · {option.pdfVersion.slice(0, 8)}
              </option>)}
            </select>
          </label>
          <label className="grid gap-1 text-sm font-medium">
            Số session cần tạo
            <input type="number" min={2} max={20} step={1} value={issueCount} className={control + " w-28"}
              disabled={busy} onChange={(event) => setIssueCount(Math.max(2, Math.min(20, Number(event.target.value) || 2)))} />
          </label>
          <button type="button" className={action} disabled={!page || busy || loadingPreviews} onClick={() =>
            page && void perform(async () => {
              const { bookId, pdfVersion, pageNumber } = page;
              setBatchIssued(0);
              for (let i = 0; i < issueCount; i += 1) {
                const { data } = await apiClient.post<Preview>(endpoint + "/previews", { bookId, pdfVersion, pageNumber });
                setPreviews((previous) => [data, ...previous]);
                setPreviewOpen(data.sessionId, true);
                setBatchIssued(i + 1);
              }
            }, "Không cấp được toàn bộ phiên V6. Các phiên đã cấp vẫn có trong danh sách.")}>
            Phát hành {issueCount} session
          </button>
        </div>
        {batchIssued !== undefined && <p className="text-sm text-gray-600" role="status">
          Đã tạo {batchIssued}/{issueCount} session trong lượt này.
        </p>}
        {previews.length > 0 && <fieldset className="space-y-2">
          <legend className="text-sm font-medium">Preview đã phát hành · {previews.length} ứng viên</legend>
          <div className="flex flex-wrap gap-2">
            {previews.map(({ sessionId }) => <label key={sessionId} className={control + " flex items-center gap-2"}>
              <input type="checkbox" checked={openSessions.includes(sessionId)}
                onChange={(event) => setPreviewOpen(sessionId, event.target.checked)} />
              <span className="font-mono">{sessionId}</span>
            </label>)}
          </div>
        </fieldset>}
        <div className="grid gap-3 lg:grid-cols-2">
          {previews.filter((preview) => openSessions.includes(preview.sessionId)).map((preview) =>
            <PreviewCard key={preview.sessionId} preview={preview} topMatch={preview.sessionId === winner} />)}
        </div>
      </section>
      <section className="space-y-4 rounded-lg border border-gray-200 bg-white p-4">
        <h2 className="font-semibold text-gray-900">Chấm ảnh điện thoại</h2>
        <div className="flex flex-wrap items-end gap-3">
          <label className="grid gap-1 text-sm font-medium">
            Ảnh JPEG hoặc PNG
            <input className={control} type="file" accept="image/jpeg,image/png" disabled={busy}
              onChange={(event) => { setCapture(event.target.files?.[0]); setResult(undefined); }} />
          </label>
          <button type="button" className={action} disabled={!page || !mediaType || busy || loadingPreviews || !previews.length} onClick={() =>
            page && capture && mediaType && void perform(async () => {
              setResult(undefined);
              const { bookId, pdfVersion, pageNumber } = page;
              const { data } = await apiClient.post<Result>(endpoint + "/trace", capture, {
                params: { bookId, pdfVersion, pageNumber },
                headers: { "Content-Type": mediaType },
                timeout: previews.length > 64 ? 920_000 : 190_000,
              });
              setResult(data);
            }, "Không chấm được ảnh. Kiểm tra định dạng và trang đã chọn.")}>
            Chạy Decoder V6
          </button>
        </div>
        {capture && !mediaType && <p role="alert" className="text-sm text-red-800">Hãy chọn ảnh JPEG hoặc PNG.</p>}
        {page && !loadingPreviews && previews.length === 0 &&
          <p className="text-sm text-gray-600">Phát hành một preview cho trang này để bắt đầu chấm.</p>}
        {previews.length === 1 && <p className="text-sm text-gray-600">
          Bạn có thể xem điểm với một session. Phát hành thêm một session cùng trang để tính Z-margin và xét vượt ngưỡng.
        </p>}
        {busy && <p role="status" className="text-sm text-gray-500">Đang xử lý…</p>}
        {result && <dl className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {stats.map(([label, value]) => <div key={label} className="rounded-md bg-gray-50 p-3">
            <dt className="text-xs text-gray-600">{label}</dt>
            <dd className="break-all font-semibold tabular-nums text-gray-900">{value}</dd>
          </div>)}
        </dl>}
        {winner && !openSessions.includes(winner) && previews.some((preview) => preview.sessionId === winner) &&
          <button type="button" className={control} onClick={() => setPreviewOpen(winner, true)}>
            Mở preview của Top-1
          </button>}
      </section>
    </div>
  );
}
