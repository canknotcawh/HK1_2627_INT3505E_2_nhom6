import { useEffect, useRef, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";
import { Link } from "react-router-dom";

import apiClient from "../lib/api-client";

type Ranking = {
  bookId: string;
  configVersion: string;
  margin: number | null;
  candidates: { sessionId: string; score: number }[];
  validBlocks: number;
  validCoefficients: number;
  branches: string[];
  validation: {
    thresholdPassed: boolean;
    marginPassed: boolean;
    evidencePassed: boolean;
    alignmentPassed: boolean;
    issuancePassed: boolean;
  };
};

type Trace = {
  status: "MATCHED" | "INSUFFICIENT_EVIDENCE";
  method: "QR" | "DWT_SPREAD_SPECTRUM";
  algorithmVersion: string;
  matchedSessionId: string | null;
  pageMatch: { pageNumber: number; matchingMethod: string; visibleFraction: number | null } | null;
  thresholds: { detection: number; minimumMargin: number } | null;
  rankings: Ranking[];
  qrEvidence: { pageNumber: number }[];
  reasonCodes: string[];
};

const reasons: Record<string, string> = {
  AMBIGUOUS_PAGE: "Ảnh phù hợp với nhiều trang.",
  NO_PAGE_MATCH: "Chưa xác định được trang PDF gốc.",
  LOW_ALIGNMENT: "Chất lượng căn chỉnh chưa đạt yêu cầu.",
  NO_CANDIDATE: "Trang này chưa có phiên V5 phù hợp trong nhật ký.",
  SINGLE_CANDIDATE: "Chỉ có một ứng viên để đối chiếu.",
  INSUFFICIENT_COEFFICIENTS: "Ảnh còn quá ít hệ số hợp lệ.",
  LOW_SCORE: "Điểm Top 1 dưới ngưỡng phát hiện.",
  LOW_MARGIN: "Chênh lệch giữa hai ứng viên đầu chưa đủ.",
  INCOMPARABLE_CONFIGURATIONS: "Các phiên dùng cấu hình watermark khác nhau.",
};

const score = (value: number | null) => value === null ? "N/A" : value.toFixed(6);
const thresholdValue = new Intl.NumberFormat("vi-VN", { minimumFractionDigits: 2, maximumFractionDigits: 6 });
const passed = (ok: boolean) => ok ? "Đạt" : "Không đạt";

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
      <h3 className="font-semibold">Ứng viên điểm cao nhất</h3>
      <p className="mt-1 break-words">{reader ?? "Đang tải tên người đọc…"}</p>
      <p className="mt-1">
        <Link to={`/admin/logs?fingerprint=${encodeURIComponent(sessionId)}`} className="font-mono underline">{sessionId}</Link>
        {" · Điểm "}<span className="tabular-nums">{score(candidate.score)}</span>
        {" · "}{passed(thresholdPassed)} ngưỡng điểm
      </p>
    </div>
  );
}

function CandidateRanking({ ranking, showConfig }: {
  ranking: Ranking;
  showConfig: boolean;
}) {
  const { validation } = ranking;
  const leader = ranking.candidates[0];
  return (
    <div className="space-y-3">
      {showConfig && <p className="break-all text-sm">Cấu hình {ranking.configVersion} · Sách {ranking.bookId}</p>}
      {leader && <LeadingCandidate key={leader.sessionId} candidate={leader} thresholdPassed={validation.thresholdPassed} />}
      <dl className="grid grid-cols-1 gap-2 text-sm sm:grid-cols-2">
        <div>
          <dt className="text-muted-foreground">Chênh lệch Top 1–Top 2</dt>
          <dd>{score(ranking.margin)}{ranking.margin === null ? "" : ` · ${passed(validation.marginPassed)}`}</dd>
        </div>
        <div>
          <dt className="text-muted-foreground">Bằng chứng</dt>
          <dd>{ranking.validBlocks} block · {ranking.validCoefficients} hệ số · {passed(validation.evidencePassed)}</dd>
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
              <tr><th scope="col" className="p-2">Hạng</th><th scope="col" className="p-2">Session ID</th>
                <th scope="col" className="p-2">Điểm tổng hợp</th></tr>
            </thead>
            <tbody>
              {ranking.candidates.map((candidate, index) => (
                <tr className="border-b" key={candidate.sessionId}>
                  <td className="p-2 tabular-nums">{index + 1}</td>
                  <td className="p-2 font-mono">{candidate.sessionId}</td>
                  <td className="p-2 tabular-nums">{score(candidate.score)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
    </div>
  );
}

function TraceResult({ trace }: { trace: Trace }) {
  return (
    <section aria-label="Kết quả phân tích" className="space-y-4 rounded-xl border bg-card p-4">
      <div role="status">
        <h2 className="font-semibold">{trace.status === "MATCHED" ? "Đạt điều kiện" : "Không đạt"}</h2>
        {trace.matchedSessionId && (
          <p className="text-sm">
            Mã phiên{" "}
            <Link to={`/admin/logs?fingerprint=${encodeURIComponent(trace.matchedSessionId)}`} className="font-mono underline">
              {trace.matchedSessionId}
            </Link>
            {" · "}{trace.method === "QR" ? `QR (${trace.qrEvidence.length} dấu)` : trace.algorithmVersion}
          </p>
        )}
        {trace.pageMatch && <p className="text-sm text-muted-foreground">Trang {trace.pageMatch.pageNumber} · {trace.pageMatch.matchingMethod}</p>}
        {trace.reasonCodes.length > 0 && (
          <ul className="list-inside list-disc text-sm">
            {trace.reasonCodes.map((reason) => <li key={reason}>{reasons[reason] ?? reason}</li>)}
          </ul>
        )}
      </div>
      {trace.thresholds && (
        <dl className="grid grid-cols-1 gap-2 border-b pb-3 text-sm sm:grid-cols-2">
          <div>
            <dt className="text-muted-foreground">Ngưỡng phát hiện</dt>
            <dd className="tabular-nums">{thresholdValue.format(trace.thresholds.detection)}</dd>
          </div>
          <div>
            <dt className="text-muted-foreground">Chênh lệch tối thiểu</dt>
            <dd className="tabular-nums">{thresholdValue.format(trace.thresholds.minimumMargin)}</dd>
          </div>
        </dl>
      )}
      {trace.thresholds && !trace.rankings.some((ranking) => ranking.candidates.length > 0)
        && <p className="text-sm">Chưa có ứng viên được chấm điểm.</p>}
      {trace.rankings.map((ranking) => (
        <CandidateRanking key={`${ranking.bookId}:${ranking.configVersion}`} ranking={ranking}
          showConfig={trace.rankings.length > 1} />
      ))}
      {trace.status === "MATCHED" && <p className="text-sm text-muted-foreground">Kết quả xác định phiên phát hành của bản đọc thử.</p>}
    </section>
  );
}

export default function DevPage() {
  const [file, setFile] = useState<File>();
  const [previewUrl, setPreviewUrl] = useState<string>();
  const [trace, setTrace] = useState<Trace>();
  const [error, setError] = useState<string>();
  const [busy, setBusy] = useState(false);
  const active = useRef<AbortController | null>(null);

  useEffect(() => () => {
    if (previewUrl) URL.revokeObjectURL(previewUrl);
  }, [previewUrl]);

  useEffect(() => () => active.current?.abort(), []);

  async function analyze(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!file || active.current) return;
    const request = new AbortController();
    active.current = request;
    setBusy(true);
    setError(undefined);
    setTrace(undefined);
    try {
      const { data } = await apiClient.post<Trace>("/admin/page-matching/analyze", file, {
        headers: { "Content-Type": file.type },
        signal: request.signal,
        timeout: 180_000,
      });
      setTrace(data);
    } catch (failure) {
      if (request.signal.aborted) return;
      const status = isAxiosError(failure) ? failure.response?.status : undefined;
      setError(status === 400 || status === 413 || status === 415 || status === 422
        ? "Ảnh không hợp lệ hoặc vượt giới hạn tải lên."
        : status === 504
          ? "Phân tích quá thời gian. Hãy thử lại."
          : "Hệ thống chưa xử lý được ảnh. Hãy thử lại.");
    } finally {
      active.current = null;
      if (!request.signal.aborted) setBusy(false);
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
              setTrace(undefined);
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
        <button type="submit" disabled={!file || busy}
          className="rounded-md bg-primary px-4 py-2 text-sm font-medium text-primary-foreground disabled:opacity-50">
          {busy ? "Đang phân tích…" : "Bắt đầu phân tích"}
        </button>
        {error && <p role="alert" className="text-sm text-destructive">{error}</p>}
      </form>
      {trace && <TraceResult trace={trace} />}
    </main>
  );
}
