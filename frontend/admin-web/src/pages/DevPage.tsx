import { useEffect, useRef, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";
import { Link } from "react-router-dom";

import apiClient from "../lib/api-client";

type Ranking = {
  bookId: string;
  configVersion: string;
  zMargin: number | null;
  candidates: {
    sessionId: string;
    score: number | null;
    zScore: number | null;
    empiricalPValue: number | null;
    normalPValue: number | null;
    adjustedPValue: number | null;
    logNormalPValue: number | null;
    logAdjustedPValue: number | null;
  }[];
  nullStatistics: {
    mean: number | null;
    standardDeviation: number | null;
    requestedSamples: number;
    validSamples: number;
    empiricalResolution: number | null;
    hypotheses: number;
  } | null;
  validBlocks: number;
  validCoefficients: number;
  branches: string[];
  validation: {
    thresholdPassed: boolean;
    marginPassed: boolean | null;
    adjustedPValuePassed: boolean;
    evidencePassed: boolean;
    alignmentPassed: boolean;
    issuancePassed: boolean;
    nullStatisticsPassed: boolean;
    nullModelValidated: boolean;
    singleCandidateValidated: boolean;
    tieFree: boolean;
    comparableGroups: boolean;
  };
};

type Trace = {
  status: "MATCHED" | "INSUFFICIENT_EVIDENCE" | "PAGE_NOT_FOUND" | "AMBIGUOUS_PAGE" | "ALIGNMENT_FAILED";
  method: "QR" | "DWT_SPREAD_SPECTRUM";
  algorithmVersion: string;
  matchedSessionId: string | null;
  pageMatch: { pageNumber: number; matchingMethod: string; visibleFraction: number | null } | null;
  thresholds: {
    minimumZScore: number;
    minimumZMargin: number;
    maximumAdjustedPValue: number;
    nullSamples: number;
  } | null;
  rankings: Ranking[];
  qrEvidence: { pageNumber: number }[];
  reasonCodes: string[];
};

const reasons: Record<string, string> = {
  AMBIGUOUS_PAGE: "Ảnh phù hợp với nhiều trang.",
  PAGE_NOT_FOUND: "Chưa xác định được trang PDF gốc.",
  ALIGNMENT_FAILED: "Không thể căn chỉnh ảnh với trang đã chọn.",
  QR_SELECTION_CONFLICT: "Thông tin QR đã xác minh khác với trang, sách hoặc phiên bản PDF đã chọn.",
  NO_PAGE_MATCH: "Chưa xác định được trang PDF gốc.",
  LOW_ALIGNMENT: "Chất lượng căn chỉnh chưa đạt yêu cầu.",
  NO_CANDIDATE: "Trang này chưa có phiên V5 phù hợp trong nhật ký.",
  SINGLE_CANDIDATE: "Chỉ có một ứng viên để đối chiếu.",
  INSUFFICIENT_COEFFICIENTS: "Ảnh còn quá ít hệ số hợp lệ.",
  INVALID_ISSUANCE: "Nhật ký phát hành chưa đủ điều kiện xác nhận.",
  LOW_Z_SCORE: "Z-score Top 1 dưới ngưỡng phát hiện.",
  LOW_Z_MARGIN: "Chênh lệch Z-score giữa hai ứng viên đầu chưa đủ.",
  HIGH_ADJUSTED_P_VALUE: "Adjusted p-value vượt ngưỡng kiểm định.",
  INVALID_NULL_STATISTICS: "Thống kê đối chứng chưa đủ điều kiện kiểm định.",
  MISSING_CANDIDATE_SCORE: "Có ứng viên thiếu điểm hợp lệ.",
  TIED_SCORE: "Hai ứng viên đầu có cùng điểm.",
  NULL_MODEL_NOT_VALIDATED: "Mô hình đối chứng chưa được phê duyệt cho cấu hình kiểm định này.",
  SINGLE_CANDIDATE_NOT_VALIDATED: "Cấu hình kiểm định này chưa được phê duyệt cho trường hợp chỉ có một ứng viên.",
  INCOMPARABLE_CONFIGURATIONS: "Các phiên dùng cấu hình watermark khác nhau.",
};

const score = (value: number | null | undefined) =>
  typeof value === "number" && Number.isFinite(value) ? value.toFixed(6) : "N/A";
const thresholdValue = new Intl.NumberFormat("vi-VN", { minimumFractionDigits: 2, maximumFractionDigits: 6 });
const passed = (ok: boolean | null) => ok === null ? "N/A" : ok ? "Đạt" : "Không đạt";

function pValue(value: number | null | undefined, logValue?: number | null) {
  if (typeof logValue === "number" && Number.isFinite(logValue) && logValue < Math.log(1e-308)) {
    const log10 = logValue / Math.LN10;
    const exponent = Math.floor(log10);
    const mantissa = (10 ** (log10 - exponent)).toFixed(3);
    return mantissa === "10.000" ? `1.000e${exponent + 1}` : `${mantissa}e${exponent}`;
  }
  return typeof value === "number" && Number.isFinite(value) ? value.toExponential(3) : "N/A";
}

function LeadingCandidate({ candidate, thresholdPassed }: {
  candidate: Ranking["candidates"][number];
  thresholdPassed: boolean;
}) {
  const { sessionId } = candidate;
  const [reader, setReader] = useState<string>();

  useEffect(() => {
    const request = new AbortController();
    apiClient.get<{ readerName: string | null; userId: string | null }>("/admin/book-preview-logs/lookup", {
      params: { fingerprint: sessionId },
      signal: request.signal,
    }).then(({ data }) => {
      if (!request.signal.aborted) setReader(data.readerName ?? (data.userId ? "Chưa có tên" : "Khách"));
    }).catch(() => {
      if (!request.signal.aborted) setReader("Không tải được tên người đọc");
    });
    return () => request.abort();
  }, [sessionId]);

  return (
    <div className="rounded-md border bg-muted/40 p-3 text-sm">
      <h3 className="font-semibold">Ứng viên đầu bảng</h3>
      <p className="mt-1 break-words">{reader ?? "Đang tải tên người đọc…"}</p>
      <p className="mt-1">
        <Link to={`/admin/logs?fingerprint=${encodeURIComponent(sessionId)}`} className="font-mono underline">{sessionId}</Link>
        {" · Cosine "}<span className="tabular-nums">{score(candidate.score)}</span>
        {" · Z-score "}<span className="tabular-nums">{score(candidate.zScore)}</span>
        {" · "}{passed(thresholdPassed)} ngưỡng Z-score
      </p>
    </div>
  );
}

function CandidateRanking({ ranking, showConfig }: {
  ranking: Ranking;
  showConfig: boolean;
}) {
  const { validation, nullStatistics } = ranking;
  const leader = ranking.candidates[0];
  return (
    <div className="space-y-3">
      {showConfig && <p className="break-all text-sm">Cấu hình {ranking.configVersion} · Sách {ranking.bookId}</p>}
      {leader && <LeadingCandidate key={leader.sessionId} candidate={leader} thresholdPassed={validation.thresholdPassed} />}
      <dl className="grid grid-cols-1 gap-2 text-sm sm:grid-cols-2">
        <div>
          <dt className="text-muted-foreground">Chênh lệch Z-score Top 1–Top 2</dt>
          <dd>{score(ranking.zMargin)}{ranking.zMargin === null ? "" : ` · ${passed(validation.marginPassed)}`}</dd>
        </div>
        <div>
          <dt className="text-muted-foreground">Bằng chứng</dt>
          <dd>{passed(validation.evidencePassed)}</dd>
        </div>
        <div>
          <dt className="text-muted-foreground">Căn chỉnh / Nhật ký phát hành</dt>
          <dd>{passed(validation.alignmentPassed)} / {passed(validation.issuancePassed)}</dd>
        </div>
      </dl>
      {ranking.candidates.length > 0 && (
        <div className="overflow-x-auto">
          <table className="w-full text-left text-sm">
            <thead className="border-b">
              <tr>
                <th scope="col" className="p-2">Hạng</th>
                <th scope="col" className="p-2">Session ID</th>
                <th scope="col" className="p-2">Cosine</th>
                <th scope="col" className="p-2">Z-score</th>
                <th scope="col" className="p-2">Adjusted p-value</th>
              </tr>
            </thead>
            <tbody>
              {ranking.candidates.map((candidate, index) => (
                <tr className="border-b" key={candidate.sessionId}>
                  <td className="p-2 tabular-nums">{index + 1}</td>
                  <td className="p-2 font-mono">{candidate.sessionId}</td>
                  <td className="p-2 tabular-nums">{score(candidate.score)}</td>
                  <td className="p-2 tabular-nums">{score(candidate.zScore)}</td>
                  <td className="p-2 tabular-nums">{pValue(candidate.adjustedPValue, candidate.logAdjustedPValue)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <details className="space-y-3 rounded-md border p-3 text-sm">
        <summary className="cursor-pointer font-medium">Chi tiết kiểm định</summary>
        <dl className="grid grid-cols-1 gap-2 sm:grid-cols-2">
          <div>
            <dt className="text-muted-foreground">Trung bình / Độ lệch chuẩn mẫu đối chứng</dt>
            <dd className="tabular-nums">{score(nullStatistics?.mean ?? null)} / {score(nullStatistics?.standardDeviation ?? null)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Mẫu hợp lệ / Mẫu yêu cầu</dt>
            <dd>{nullStatistics ? `${nullStatistics.validSamples} / ${nullStatistics.requestedSamples}` : "N/A"}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Bằng chứng hợp lệ</dt>
            <dd>{ranking.validBlocks} block · {ranking.validCoefficients} hệ số</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Độ phân giải thực nghiệm</dt>
            <dd className="tabular-nums">{pValue(nullStatistics?.empiricalResolution ?? null)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Số giả thuyết dùng cho Bonferroni</dt>
            <dd>{nullStatistics?.hypotheses ?? "N/A"}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Ngưỡng adjusted p-value / Thống kê đối chứng</dt>
            <dd>{passed(validation.adjustedPValuePassed)} / {passed(validation.nullStatisticsPassed)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Phê duyệt mô hình đối chứng</dt>
            <dd>{validation.nullModelValidated ? "Đã phê duyệt" : "Chưa phê duyệt"}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Phê duyệt trường hợp một ứng viên</dt>
            <dd>{ranking.candidates.length === 1 ? (validation.singleCandidateValidated ? "Đã phê duyệt" : "Chưa phê duyệt") : "N/A"}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Phân định điểm / Khả năng so sánh giữa nhóm</dt>
            <dd>{passed(validation.tieFree)} / {passed(validation.comparableGroups)}</dd>
          </div>
        </dl>
        {ranking.candidates.length > 0 && (
          <div className="overflow-x-auto">
            <table className="w-full text-left">
              <thead className="border-b">
                <tr>
                  <th scope="col" className="p-2">Session ID</th>
                  <th scope="col" className="p-2">Empirical p-value</th>
                  <th scope="col" className="p-2">Normal p-value</th>
                </tr>
              </thead>
              <tbody>
                {ranking.candidates.map((candidate) => (
                  <tr key={candidate.sessionId} className="border-b">
                    <td className="p-2 font-mono">{candidate.sessionId}</td>
                    <td className="p-2 tabular-nums">{pValue(candidate.empiricalPValue)}</td>
                    <td className="p-2 tabular-nums">{pValue(candidate.normalPValue, candidate.logNormalPValue)}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
      </details>
    </div>
  );
}

function TraceResult({ trace }: { trace: Trace }) {
  const titles: Record<Trace["status"], string> = {
    MATCHED: "Đạt điều kiện",
    INSUFFICIENT_EVIDENCE: "Không đạt",
    PAGE_NOT_FOUND: "Không tìm được trang",
    AMBIGUOUS_PAGE: "Chưa xác định được trang duy nhất",
    ALIGNMENT_FAILED: "Căn chỉnh thất bại",
  };
  return (
    <section aria-label="Kết quả phân tích" className="space-y-4 rounded-xl border bg-card p-4">
      <div role="status">
        <h2 className="font-semibold">{titles[trace.status]}</h2>
        {trace.status === "MATCHED" && trace.matchedSessionId && (
          <p className="text-sm">
            Mã phiên{" "}
            <Link to={`/admin/logs?fingerprint=${encodeURIComponent(trace.matchedSessionId)}`} className="font-mono underline">
              {trace.matchedSessionId}
            </Link>
            {" · "}{trace.method === "QR" ? `QR (${trace.qrEvidence.length} dấu)` : trace.algorithmVersion}
          </p>
        )}
        {trace.pageMatch && <p className="text-sm text-muted-foreground">Trang {trace.pageMatch.pageNumber} · {trace.pageMatch.matchingMethod}</p>}
        {trace.reasonCodes.includes("QR_SELECTION_CONFLICT") && (
          <p className="text-sm">Trang QR đã xác minh {Array.from(new Set(trace.qrEvidence.map((region) => region.pageNumber))).join(", ")}</p>
        )}
        {(trace.status === "PAGE_NOT_FOUND" || trace.status === "AMBIGUOUS_PAGE") && (
          <p className="text-sm">Hãy thử chế độ Chọn sách và trang.</p>
        )}
        {trace.reasonCodes.length > 0 && (
          <ul className="list-inside list-disc text-sm">
            {trace.reasonCodes.map((reason) => <li key={reason}>{reasons[reason] ?? reason}</li>)}
          </ul>
        )}
      </div>
      {trace.thresholds && (
        <dl className="grid grid-cols-1 gap-2 border-b pb-3 text-sm sm:grid-cols-2">
          <div>
            <dt className="text-muted-foreground">Z-score Top 1 tối thiểu</dt>
            <dd className="tabular-nums">{thresholdValue.format(trace.thresholds.minimumZScore)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Chênh lệch Z-score tối thiểu</dt>
            <dd className="tabular-nums">{thresholdValue.format(trace.thresholds.minimumZMargin)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Adjusted p-value tối đa</dt>
            <dd className="tabular-nums">{pValue(trace.thresholds.maximumAdjustedPValue)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Số mẫu đối chứng yêu cầu mỗi nhóm</dt>
            <dd>{trace.thresholds.nullSamples}</dd>
          </div>
        </dl>
      )}
      {trace.thresholds && !trace.rankings.some((ranking) => ranking.candidates.length > 0)
        && <p className="text-sm">Chưa có ứng viên được chấm điểm.</p>}
      {trace.rankings.some((ranking) => ranking.candidates.length > 0) && (
        <p className="text-sm text-muted-foreground">
          Normal p-value và adjusted p-value là ước lượng theo giả định chuẩn.
          Các p-value diễn tả độ hiếm của điểm dưới giả thuyết đối chứng.
        </p>
      )}
      {trace.rankings.map((ranking, index) => (
        <CandidateRanking key={`${ranking.bookId}:${ranking.configVersion}:${index}`} ranking={ranking}
          showConfig={trace.rankings.length > 1} />
      ))}
      {trace.status === "MATCHED" && <p className="text-sm text-muted-foreground">Kết quả xác định phiên phát hành của bản đọc thử.</p>}
    </section>
  );
}

type PageOption = { bookId: string; title: string; pdfVersion: string; pageNumber: number };
type Job = {
  jobId: string;
  state: "QUEUED" | "RUNNING" | "SUCCEEDED" | "FAILED" | "TIMED_OUT" | "CANCELLED";
  stage: string;
  elapsedMs: number;
  errorCode: string | null;
  cause: string | null;
  result: Trace | null;
};

const JOB_ENDPOINT = "/admin/dev/analysis-jobs";
const JOB_STORAGE = "lms-admin.active-analysis";
const stages: Record<string, string> = {
  QUEUED: "Chờ xử lý",
  WORKER_START: "Khởi động worker",
  IMAGE_DECODE: "Đọc ảnh",
  QR: "Kiểm tra QR",
  PAGE_MATCHING: "Tìm trang",
  VALIDATE_SELECTION: "Kiểm tra trang đã chọn",
  OCR: "Đọc văn bản trong ảnh (OCR)",
  OCR_INIT: "Khởi tạo OCR",
  INDEX_METADATA: "Đọc chỉ mục PDF",
  CANDIDATE_RETRIEVAL: "Tìm trang ứng viên",
  TEXT_RETRIEVAL: "Tìm trang theo văn bản",
  SIFT_EXTRACTION: "Trích xuất đặc trưng SIFT",
  SIFT_MATCHING: "Đối chiếu đặc trưng SIFT",
  SIFT_GEOMETRY: "Kiểm tra hình học",
  LIGHTGLUE_INIT: "Khởi tạo LightGlue",
  LIGHTGLUE: "Đối chiếu bằng LightGlue",
  ALIGNMENT: "Căn chỉnh",
  ISSUANCE: "Kiểm tra nhật ký phát hành",
  VISIBILITY_MASK: "Kiểm tra vùng ảnh quan sát được",
  PREPROCESSING: "Tiền xử lý",
  FINGERPRINT: "Trích xuất fingerprint",
  D7: "Tính điểm fingerprint (D7)",
  D8: "Kiểm định thống kê (D8)",
};

const activeJob = (job: Job) => job.state === "QUEUED" || job.state === "RUNNING";

function submissionKey() {
  const bytes = crypto.getRandomValues(new Uint8Array(16));
  bytes[6] = (bytes[6] & 0x0f) | 0x40;
  bytes[8] = (bytes[8] & 0x3f) | 0x80;
  const hex = Array.from(bytes, (value) => value.toString(16).padStart(2, "0")).join("");
  return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join("-");
}

function jobMessage(job: Job) {
  const stage = stages[job.stage] ?? job.stage;
  if (job.state === "TIMED_OUT") return `Quá thời gian ở bước ${stage}.`;
  if (job.state === "CANCELLED") return "Đã hủy phân tích.";
  if (job.errorCode === "INVALID_PAGE_SELECTION") return "Sách, phiên bản PDF hoặc số trang không hợp lệ.";
  if (job.errorCode === "INVALID_IMAGE") return "Ảnh không hợp lệ hoặc vượt giới hạn xử lý.";
  if (job.state === "FAILED") return `Lỗi xử lý ở bước ${stage}.`;
  return stage;
}

export default function DevPage() {
  const [file, setFile] = useState<File>();
  const [previewUrl, setPreviewUrl] = useState<string>();
  const [error, setError] = useState<string>();
  const [manual, setManual] = useState(false);
  const [options, setOptions] = useState<PageOption[]>();
  const [bookId, setBookId] = useState("");
  const [pdfVersion, setPdfVersion] = useState("");
  const [pageNumber, setPageNumber] = useState("");
  const [jobId, setJobId] = useState(() => sessionStorage.getItem(JOB_STORAGE));
  const [job, setJob] = useState<Job>();
  const [submitting, setSubmitting] = useState(false);
  const [cancelling, setCancelling] = useState(false);
  const submitRequest = useRef<AbortController | null>(null);
  const submission = useRef<{ file: File; selection: string; key: string } | null>(null);
  const busy = submitting || !!jobId && (!job || activeJob(job));
  const books = Array.from(new Map(options?.map((option) => [option.bookId, option.title])));
  const versions = Array.from(new Set(options?.filter((option) => option.bookId === bookId).map((option) => option.pdfVersion)));
  const pages = options?.filter((option) => option.bookId === bookId && option.pdfVersion === pdfVersion) ?? [];

  useEffect(() => () => {
    if (previewUrl) URL.revokeObjectURL(previewUrl);
  }, [previewUrl]);

  useEffect(() => () => submitRequest.current?.abort(), []);

  useEffect(() => {
    if (!manual || options) return;
    const request = new AbortController();
    apiClient.get<PageOption[]>(`${JOB_ENDPOINT}/pages`, { signal: request.signal })
      .then(({ data }) => setOptions(data))
      .catch(() => {
        if (!request.signal.aborted) setError("Không tải được danh sách trang đã lập chỉ mục.");
      });
    return () => request.abort();
  }, [manual, options]);

  useEffect(() => {
    if (!jobId) return;
    const request = new AbortController();
    let timer: ReturnType<typeof setTimeout>;
    let delay = 1_500;
    async function poll() {
      try {
        const { data } = await apiClient.get<Job>(`${JOB_ENDPOINT}/${jobId}`, {
          signal: request.signal,
          timeout: 8_000,
        });
        if (request.signal.aborted) return;
        setJob((previous) => previous?.jobId === data.jobId && !activeJob(previous) ? previous : data);
        setError(undefined);
        if (!activeJob(data)) {
          setCancelling(false);
          return;
        }
      } catch (failure) {
        if (request.signal.aborted) return;
        if (isAxiosError(failure) && failure.response?.status === 404) {
          sessionStorage.removeItem(JOB_STORAGE);
          setJobId(null);
          setJob(undefined);
          setError("Không tìm thấy lượt phân tích hoặc kết quả đã hết hạn.");
          return;
        }
        setError("Tạm thời chưa lấy được trạng thái. Hệ thống sẽ thử lại.");
        delay = Math.min(5_000, Math.round(delay * 1.5));
      }
      timer = setTimeout(poll, delay);
    }
    timer = setTimeout(poll, 1_500);
    return () => {
      request.abort();
      clearTimeout(timer);
    };
  }, [jobId]);

  async function analyze(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!file || busy || submitRequest.current) return;
    const params = manual ? { bookId, pdfVersion, pageNumber } : undefined;
    const selection = JSON.stringify(params) ?? "";
    if (submission.current?.file !== file || submission.current?.selection !== selection) {
      submission.current = { file, selection, key: submissionKey() };
    }
    const request = new AbortController();
    submitRequest.current = request;
    setSubmitting(true);
    setError(undefined);
    try {
      const { data } = await apiClient.post<Job>(JOB_ENDPOINT, file, {
        params,
        headers: { "Content-Type": file.type, "Idempotency-Key": submission.current.key },
        signal: request.signal,
        timeout: 20_000,
      });
      if (!request.signal.aborted) {
        submission.current = null;
        sessionStorage.setItem(JOB_STORAGE, data.jobId);
        setJob(data);
        setJobId(data.jobId);
      }
    } catch (failure) {
      if (request.signal.aborted) return;
      const status = isAxiosError(failure) ? failure.response?.status : undefined;
      setError(status === 503 ? "Hàng đợi đang đầy. Hãy thử lại sau."
        : status === 422 && manual ? "Kiểm tra lại ảnh và trang PDF đã chọn."
        : status === 400 || status === 413 || status === 415 || status === 422
          ? "Ảnh không hợp lệ hoặc vượt giới hạn tải lên."
          : "Chưa nhận được mã lượt phân tích. Hãy thử lại.");
    } finally {
      submitRequest.current = null;
      if (!request.signal.aborted) setSubmitting(false);
    }
  }

  async function cancel() {
    if (!jobId || cancelling) return;
    setCancelling(true);
    setError(undefined);
    try {
      const { data } = await apiClient.post<Job>(`${JOB_ENDPOINT}/${jobId}/cancel`, null, { timeout: 8_000 });
      setJob((previous) => previous?.jobId === jobId && activeJob(previous) ? data : previous);
      if (!activeJob(data)) setCancelling(false);
    } catch {
      setCancelling(false);
      setError("Chưa gửi được yêu cầu hủy. Hãy thử lại.");
    }
  }

  return (
    <main className="mx-auto max-w-4xl space-y-5 p-4">
      <h1 className="text-xl font-semibold">Phân tích ảnh đọc thử</h1>
      <form className="space-y-4 rounded-xl border bg-card p-4" onSubmit={analyze} aria-busy={busy}>
        <label className="block text-sm font-medium">
          Ảnh nghi vấn
          <input className="mt-1 block max-w-full text-sm" type="file" accept="image/png,image/jpeg"
            disabled={busy}
            onChange={(event) => {
              const chosen = event.target.files?.[0];
              if (job && !activeJob(job)) {
                sessionStorage.removeItem(JOB_STORAGE);
                setJobId(null);
                setJob(undefined);
              }
              setPreviewUrl(undefined);
              if (chosen && (!["image/png", "image/jpeg"].includes(chosen.type) || chosen.size > 10_000_000)) {
                setError("Chọn ảnh PNG hoặc JPEG, tối đa 10 MB.");
                setFile(undefined);
                event.target.value = "";
                return;
              }
              setError(undefined);
              setFile(chosen);
              if (chosen) setPreviewUrl(URL.createObjectURL(chosen));
            }}
          />
        </label>
        {file && previewUrl && (
          <img className="max-h-80 max-w-full rounded border object-contain" src={previewUrl} alt="Xem trước ảnh nghi vấn" />
        )}
        <fieldset disabled={busy} className="space-y-2">
          <legend className="text-sm font-medium">Chế độ phân tích</legend>
          <div className="flex flex-wrap gap-4 text-sm">
            <label><input type="radio" name="analysisMode" checked={!manual} onChange={() => setManual(false)} /> Tự động tìm trang</label>
            <label><input type="radio" name="analysisMode" checked={manual} onChange={() => { setError(undefined); setManual(true); }} /> Chọn sách và trang</label>
          </div>
          {manual && (
            <div className="grid gap-3 text-sm sm:grid-cols-3">
              <div><label htmlFor="analysis-book">Sách</label>
                <select id="analysis-book" className="mt-1 w-full rounded border bg-background p-2" value={bookId} required
                  onChange={(event) => { setBookId(event.target.value); setPdfVersion(""); setPageNumber(""); }}>
                  <option value="">{options ? "Chọn sách" : "Đang tải sách…"}</option>
                  {books.map(([id, title]) => <option key={id} value={id}>{title}</option>)}
                </select>
              </div>
              <div><label htmlFor="analysis-version">Phiên bản PDF</label>
                <select id="analysis-version" className="mt-1 w-full rounded border bg-background p-2" value={pdfVersion} required
                  onChange={(event) => { setPdfVersion(event.target.value); setPageNumber(""); }}>
                  <option value="">Chọn phiên bản</option>
                  {versions.map((version) => <option key={version} value={version} title={version}>{version.slice(0, 12)}</option>)}
                </select>
              </div>
              <div><label htmlFor="analysis-page">Trang PDF</label>
                <select id="analysis-page" className="mt-1 w-full rounded border bg-background p-2" value={pageNumber} required
                  onChange={(event) => setPageNumber(event.target.value)}>
                  <option value="">Chọn trang</option>
                  {pages.map((option) => <option key={option.pageNumber} value={option.pageNumber}>{option.pageNumber}</option>)}
                </select>
              </div>
              {options?.length === 0 && <p className="sm:col-span-3 text-muted-foreground">Chưa có trang đọc thử phù hợp trong chỉ mục.</p>}
            </div>
          )}
        </fieldset>
        <button type="submit" disabled={!file || busy || manual && (!bookId || !pdfVersion || !pageNumber)}
          className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground disabled:opacity-50">
          {busy ? "Đang phân tích…" : "Bắt đầu phân tích"}
        </button>
        {job && activeJob(job) && (
          <button type="button" disabled={cancelling} onClick={cancel} className="ml-3 rounded-md border px-4 py-2 text-sm">
            {cancelling ? "Đang hủy…" : "Hủy phân tích"}
          </button>
        )}
        {job && (
          <p role="status" className="text-sm text-muted-foreground">
            {job.state === "SUCCEEDED" ? "Đã phân tích" : jobMessage(job)}
            {" · "}{thresholdValue.format(job.elapsedMs / 1000)} giây
          </p>
        )}
        {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      </form>
      {job?.result && <TraceResult trace={job.result} />}
    </main>
  );
}
