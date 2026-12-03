import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { ChevronLeft, ChevronRight, RefreshCw, Search } from "lucide-react";
import { isAxiosError } from "axios";
import { Link, useSearchParams } from "react-router-dom";
import { Button } from "../components/ui/button";
import apiClient from "../lib/api-client";
import { actionErrorMessage, listErrorMessage } from "../lib/http-errors";

type PreviewLog = {
  fingerprint: string;
  bookId: string;
  bookTitle: string;
  userId: string | null;
  canaryTokenId?: string | null;
  canaryCode?: string | null;
  readerName: string | null;
  createdAt: string;
  expiresAt: string;
  pageNumbers?: number[];
};

type Box = {
  x: number;
  y: number;
  width: number;
  height: number;
};

type Region = Box & {
  fingerprint: string | null;
  pageNumber: number | null;
  correctedCodewords: number | null;
  cell?: { row: number; column: number } | null;
  original?: Box | null;
};

type Alignment = { pageNumber: number; x: number; y: number };

type Analysis = {
  analysisId: string;
  status: "QR_ONLY" | "CONFLICT" | "NOT_DETECTED";
  qrTokens: string[];
  qrRegions: Region[];
  diagnostics?: {
    width: number;
    height: number;
  };
  session: PreviewLog | null;
  alignment: Alignment | null;
  coverage?: { pageNumber: number; suspect: Box; original: Box } | null;
};

type LeakResult = {
  status: string;
  top1?: string;
  scores?: Record<string, number>;
  z?: Record<string, number>;
  topZMargin?: number;
  elapsedMs: number;
  bookTitle?: string;
  pageNumber?: number;
  bookId?: string;
  pdfVersion?: string;
  coverage?: { suspect: Box; original: Box };
};

const leakStatus: Record<string, string> = {
  qr_match: "100%",
  qr_conflict: "Phát hiện mã QR xung đột",
  above_test_thresholds: "Fingerprint V6 vượt ngưỡng",
  insufficient_evidence: "Chưa đủ bằng chứng để xác thực phiên",
  no_match: "Không căn chỉnh được ảnh với trang đã nhận diện",
  ambiguous_page: "Có nhiều trang hoặc bản sách phù hợp. Hãy dùng ảnh có vùng nội dung rộng hơn.",
  page_not_found: "Không xác định được trang từ nội dung ảnh.",
  no_candidates: "Đã tìm thấy trang, nhưng trang này chưa có ứng viên V6.",
};

type CodeOutline = Box;
type CodeMarker = Region;

type LogPage = {
  content: PreviewLog[];
  page: { number: number; totalPages: number };
};

type Filters = { q: string; from: string; to: string; canary: "" | "true" | "false" };
const noFilters: Filters = { q: "", from: "", to: "", canary: "" };

function filterParams(page: number, filters: Filters) {
  const params: Record<string, string | number> = { page };
  if (filters.q.trim()) params.q = filters.q.trim();
  if (filters.from) params.from = new Date(`${filters.from}T00:00:00`).toISOString();
  if (filters.to) params.to = new Date(`${filters.to}T23:59:59`).toISOString();
  if (filters.canary) params.hasCanary = filters.canary;
  return params;
}

const logPath = "/admin/book-preview-logs";
const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "medium" });
const inputClass = "h-10 min-w-0 flex-1 rounded-lg border border-input bg-background px-3 text-sm focus-visible:outline-2 focus-visible:outline-ring";

async function prepareEvidence(file: Blob, allowJpeg = true): Promise<Blob> {
  if (file.type === "image/png" || (allowJpeg && file.type === "image/jpeg")) return file;

  const bitmap = await createImageBitmap(file);
  try {
    const canvas = document.createElement("canvas");
    canvas.width = bitmap.width;
    canvas.height = bitmap.height;
    const context = canvas.getContext("2d");
    if (!context) throw new Error("Canvas unavailable");
    context.drawImage(bitmap, 0, 0);
    const png = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, "image/png"));
    if (!png) throw new Error("PNG encoding failed");
    return png;
  } finally {
    bitmap.close();
  }
}

async function lookupLegacyImage(image: Blob): Promise<PreviewLog> {
  const png = await prepareEvidence(image, false);
  const { data } = await apiClient.post<PreviewLog>(logPath + "/lookup-image", png, {
    headers: { "Content-Type": "image/png" },
  });
  return data;
}

function ReaderName({ log }: { log: PreviewLog }) {
  return log.userId && log.readerName ? (
    <Link className="wrap-anywhere text-primary underline underline-offset-2" to={`/admin/users/${log.userId}`}>
      {log.readerName}
    </Link>
  ) : <span className="text-muted-foreground" title={log.userId ?? undefined}>
    {log.userId ? "Tài khoản không còn tồn tại" : "Khách"}
  </span>;
}

function LogTable({ logs, label }: { logs: PreviewLog[]; label: string }) {
  return (
    <div className="overflow-x-auto">
      <table aria-label={label} className="w-full text-left text-sm">
        <thead className="border-y border-border bg-muted/50 text-muted-foreground">
          <tr>
            <th scope="col" className="px-4 py-3 font-medium">Sách</th>
            <th scope="col" className="px-4 py-3 font-medium">Mã phiên</th>
            <th scope="col" className="px-4 py-3 font-medium">Người đọc</th>
            <th scope="col" className="px-4 py-3 font-medium">Canary</th>
            <th scope="col" className="px-4 py-3 font-medium">Thời điểm mở</th>
            <th scope="col" className="px-4 py-3 font-medium">Hết hạn đọc</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-border">
          {logs.map(log => (
            <tr key={log.fingerprint}>
              <th scope="row" className="min-w-40 px-4 py-3 font-medium">{log.bookTitle}</th>
              <td className="whitespace-nowrap px-4 py-3 font-mono text-sm">{log.fingerprint}</td>
              <td className="min-w-32 px-4 py-3"><ReaderName log={log} /></td>
              <td className="whitespace-nowrap px-4 py-3">
                {log.canaryTokenId ? (
                  <Link className="font-mono text-sm text-primary underline underline-offset-2"
                    to={`/admin/canary?tokenId=${log.canaryTokenId}`}>{log.canaryCode ?? "Xem"}</Link>
                ) : <span className="text-muted-foreground">—</span>}
              </td>
              <td className="whitespace-nowrap px-4 py-3 tabular-nums">{dateTime.format(new Date(log.createdAt))}</td>
              <td className="whitespace-nowrap px-4 py-3 tabular-nums">{dateTime.format(new Date(log.expiresAt))}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function ComparisonImage({ image, label }: { image: Blob; label: string }) {
  const imageRef = useRef<HTMLImageElement>(null);

  useEffect(() => {
    const element = imageRef.current;
    if (!element) return;
    const url = URL.createObjectURL(image);
    element.src = url;
    return () => URL.revokeObjectURL(url);
  }, [image]);

  return <img ref={imageRef} alt={label} className="block max-h-[70vh] w-full rounded-lg border border-border bg-muted/30 object-contain object-top" />;
}

function MarkedImage({ image, label, markers, orientation = "none" }: {
  image: Blob;
  label: string;
  markers: CodeOutline[];
  orientation?: "none" | "from-image";
}) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    async function draw() {
      const bitmap = await createImageBitmap(image, { imageOrientation: orientation });
      try {
        const canvas = canvasRef.current;
        if (!canvas || cancelled) return;
        canvas.width = bitmap.width;
        canvas.height = bitmap.height;
        const context = canvas.getContext("2d");
        if (!context) throw new Error("Canvas unavailable");
        context.drawImage(bitmap, 0, 0);
        context.lineWidth = Math.max(2, canvas.width / 350);
        const inset = context.lineWidth / 2;
        if (markers.length > 0) {
          let left = canvas.width;
          let top = canvas.height;
          let right = 0;
          let bottom = 0;
          for (const marker of markers) {
            left = Math.min(left, marker.x);
            top = Math.min(top, marker.y);
            right = Math.max(right, marker.x + marker.width);
            bottom = Math.max(bottom, marker.y + marker.height);
          }
          context.strokeStyle = "#2563eb";
          context.strokeRect(left + inset, top + inset, right - left - 2 * inset, bottom - top - 2 * inset);
        }
      } finally {
        bitmap.close();
      }
    }
    void draw().catch(() => { if (!cancelled) setFailed(true); });
    return () => { cancelled = true; };
  }, [image, markers, orientation]);

  if (failed) return <ComparisonImage image={image} label={label} />;
  return <canvas ref={canvasRef} role="img" aria-label={`${label} có đánh dấu vùng đối chiếu`}
    className="block h-auto max-h-[70vh] w-full rounded-lg border border-border bg-muted/30 object-contain object-top" />;
}

function PageComparison({ analysis, uploadedImage }: { analysis: Analysis; uploadedImage: Blob }) {
  const log = analysis.session;
  const pageNumber = analysis.coverage?.pageNumber ?? analysis.alignment?.pageNumber ?? log?.pageNumbers?.[0];
  const [original, setOriginal] = useState<{ pageNumber: number; image?: Blob }>();
  const [markersEnabled, setShowMarkers] = useState(true);
  const fingerprint = log?.fingerprint;
  const currentOriginal = original?.pageNumber === pageNumber ? original : undefined;
  const markers: CodeMarker[] = analysis.qrRegions.filter(region => region.fingerprint);
  const alignment = analysis.alignment;
  const coverage = analysis.coverage;
  const suspectMarkers: CodeOutline[] = coverage ? [...markers, coverage.suspect] : markers;
  const referenceMarkers: CodeOutline[] = coverage ? [coverage.original] : markers.flatMap(marker => {
    if (marker.pageNumber !== pageNumber || marker.fingerprint !== fingerprint) return [];
    if (marker.original) return [{ ...marker, ...marker.original }];
    if (marker.cell || alignment?.pageNumber !== pageNumber) return [];
    return alignment ? [{ ...marker, x: marker.x + alignment.x, y: marker.y + alignment.y }] : [];
  });

  const showMarkers = markersEnabled && markers.length > 0;

  useEffect(() => {
    if (pageNumber === undefined || !fingerprint) return;
    const request = new AbortController();
    apiClient.get<Blob>(`${logPath}/original-page`, {
      params: { fingerprint, pageNumber },
      responseType: "blob", signal: request.signal,
    }).then(({ data }) => {
      if (!request.signal.aborted) setOriginal({ pageNumber, image: data });
    }).catch(() => {
      if (!request.signal.aborted) setOriginal({ pageNumber });
    });
    return () => request.abort();
  }, [fingerprint, pageNumber]);

  return (
    <div className="grid gap-3 border-t border-border px-4 py-5 sm:px-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h3 className="text-sm font-semibold">Ảnh đối chứng</h3>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={showMarkers} onChange={event => setShowMarkers(event.target.checked)} disabled={!markers.length} />
          Hiển thị
        </label>
      </div>
      <div className="grid items-start gap-4 @min-[32rem]:grid-cols-2">
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">Ảnh nghi vấn</figcaption>
          {showMarkers ? <MarkedImage image={uploadedImage} label="Ảnh nghi vấn" markers={suspectMarkers} />
            : <ComparisonImage image={uploadedImage} label="Ảnh nghi vấn" />}
        </figure>
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">Bản gốc</figcaption>
          {pageNumber === undefined ? <p className="text-sm text-muted-foreground">Chưa xác định được trang gốc.</p>
            : currentOriginal?.image ? (
              showMarkers && referenceMarkers.length > 0
                ? <MarkedImage image={currentOriginal.image} label={`Bản gốc trang ${pageNumber}`} markers={referenceMarkers} />
                : <>
                  <ComparisonImage image={currentOriginal.image} label={`Bản gốc trang ${pageNumber}`} />
                  {showMarkers && <p className="text-sm text-muted-foreground">Chưa xác định được vị trí mã trên bản gốc.</p>}
                </>
            )
              : currentOriginal ? <p className="text-sm text-destructive" role="alert">Không tải được ảnh gốc của trang này.</p>
                : <p className="text-sm text-muted-foreground" role="status">Đang tải ảnh gốc…</p>}
        </figure>
      </div>
    </div>
  );
}

const positiveColor = "text-green-700 dark:text-green-400";
const negativeColor = "text-red-700 dark:text-red-400";

function TraceDetails({ log, recoveredCode, pageNumber, bookTitle, confidence, confidenceColor, hideCode, codeLabel }: {
  log: PreviewLog | null;
  recoveredCode?: string;
  pageNumber?: number;
  bookTitle?: string;
  confidence?: string;
  confidenceColor?: string;
  hideCode?: boolean;
  codeLabel?: string;
}) {
  const pages = pageNumber == null ? log?.pageNumbers ?? [] : [pageNumber];
  return (
    <>
      <dl className="grid grid-cols-2 gap-4 text-sm @min-[24rem]:grid-cols-3">
        {!hideCode && <div className="grid gap-1">
          <dt className="text-muted-foreground">{codeLabel ?? "Mã phiên"}</dt>
          <dd className="font-mono font-medium">{log?.fingerprint ?? recoveredCode ?? "—"}</dd>
        </div>}
        <div className="grid gap-1">
          <dt className="text-muted-foreground">Độ tin cậy</dt>
          <dd className={`font-medium ${confidenceColor ?? (log ? positiveColor : "")}`}>{confidence ?? (log ? "Đã xác minh" : "Chưa xác minh")}</dd>
        </div>
        <div className="grid gap-1">
          <dt className="text-muted-foreground">Trang khớp</dt>
          <dd className="font-medium">{pages.length ? pages.join(", ") : "—"}</dd>
        </div>
      </dl>
      {(log || bookTitle) && (
        <div className="grid gap-2">
          <h3 className="text-sm font-semibold">Thông tin phiên đọc</h3>
          <dl className="grid gap-x-4 gap-y-1 text-sm @min-[24rem]:grid-cols-[auto_minmax(0,1fr)]">
            <dt className="text-muted-foreground">Sách</dt><dd>{bookTitle ?? log?.bookTitle}</dd>
            {log && <>
              <dt className="text-muted-foreground">Người đọc</dt><dd><ReaderName log={log} /></dd>
              {log.canaryTokenId && <>
                <dt className="text-muted-foreground">Canary</dt>
                <dd><Link className="text-primary underline" to={`/admin/canary?tokenId=${log.canaryTokenId}`}>
                  {log.canaryCode ? `${log.canaryCode} · ` : ""}Xem bản ghi Canary
                </Link></dd>
              </>}
              <dt className="text-muted-foreground">Thời gian mở</dt><dd>{dateTime.format(new Date(log.createdAt))}</dd>
            </>}
          </dl>
        </div>
      )}
    </>
  );
}

function LeakPageComparison({ result, uploadedImage }: {
  result: LeakResult;
  uploadedImage: Blob;
}) {
  const [reference, setReference] = useState<Blob | null>();
  const [showBox, setShowBox] = useState(true);
  const { bookId, pdfVersion, pageNumber, coverage } = result;
  const hasReference = !!bookId && !!pdfVersion && pageNumber != null;

  useEffect(() => {
    if (!hasReference) return;
    const request = new AbortController();
    apiClient.get<Blob>(logPath + "/leak-reference", {
      params: { bookId, pdfVersion, pageNumber }, responseType: "blob", signal: request.signal,
    }).then(({ data }) => { if (!request.signal.aborted) setReference(data); })
      .catch(() => { if (!request.signal.aborted) setReference(null); });
    return () => request.abort();
  }, [hasReference, bookId, pdfVersion, pageNumber]);

  return (
    <div className="grid gap-3 border-t border-border pt-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h3 className="text-sm font-semibold">Ảnh đối chứng</h3>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={showBox && !!coverage} disabled={!coverage}
            onChange={event => setShowBox(event.target.checked)} />
          Hiển thị vùng đối chiếu
        </label>
      </div>
      <div className="grid items-start gap-4 @min-[32rem]:grid-cols-2">
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">Ảnh nghi vấn</figcaption>
          {showBox && coverage ? <MarkedImage image={uploadedImage} label="Ảnh nghi vấn"
            markers={[coverage.suspect]} orientation="from-image" />
            : <ComparisonImage image={uploadedImage} label="Ảnh nghi vấn" />}
        </figure>
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">Ảnh gốc</figcaption>
          {reference ? showBox && coverage
            ? <MarkedImage image={reference} label="Ảnh gốc" markers={[coverage.original]} />
            : <ComparisonImage image={reference} label="Ảnh gốc" />
            : <p className="text-sm text-muted-foreground" role="status">
              {!hasReference ? "Chưa xác định được ảnh gốc." : reference === null ? "Không tải được ảnh gốc." : "Đang tải ảnh gốc…"}
            </p>}
        </figure>
      </div>
    </div>
  );
}

function LeakTraceResult({ result, uploadedImage }: { result: LeakResult; uploadedImage: Blob }) {
  const [log, setLog] = useState<PreviewLog | null>(null);
  const top = result.top1;
  const cosine = top ? result.scores?.[top] : undefined;
  const negative = cosine != null && cosine < 0;
  const confirmed = !negative && (result.status === "above_test_thresholds" || result.status === "qr_match");
  const cosineColor = negative ? negativeColor : confirmed && cosine != null && cosine > 0 ? positiveColor : "";
  const status = negative ? "Không đủ để kết luận" : leakStatus[result.status] ?? result.status;

  useEffect(() => {
    if (!confirmed || !top) return;
    const request = new AbortController();
    apiClient.get<PreviewLog>(logPath + "/lookup", { params: { fingerprint: top }, signal: request.signal })
      .then(({ data }) => { if (!request.signal.aborted) setLog(data); })
      .catch(() => { /* The detector result remains available without a reading log. */ });
    return () => request.abort();
  }, [confirmed, top]);

  return (
    <section aria-labelledby="trace-result-heading" className="@container grid gap-4 border-t border-border px-4 py-5 wrap-anywhere sm:px-5">
      <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
      <TraceDetails log={confirmed && log?.fingerprint === top ? log : null} recoveredCode={negative ? undefined : top}
        hideCode={negative} codeLabel={top && !confirmed ? "Top-1 tham khảo" : undefined}
        confidence={status} confidenceColor={result.status === "qr_match" && confirmed ? positiveColor : cosineColor}
        pageNumber={result.pageNumber} bookTitle={result.bookTitle} />
      <dl className="grid gap-x-5 gap-y-2 text-sm sm:grid-cols-2">
        {result.scores && <div><dt className="text-muted-foreground">Cosine</dt><dd className={cosineColor}>{cosine?.toFixed(6) ?? "—"}</dd></div>}
        {result.z && <div><dt className="text-muted-foreground">Z-score</dt><dd>{(top ? result.z[top] : undefined)?.toFixed(2) ?? "—"}</dd></div>}
        {result.topZMargin != null && <div><dt className="text-muted-foreground">Z-margin</dt><dd>{result.topZMargin.toFixed(2)}</dd></div>}
        <div><dt className="text-muted-foreground">Thời gian</dt><dd>{(result.elapsedMs / 1000).toFixed(2)} giây</dd></div>
      </dl>
      <LeakPageComparison result={result} uploadedImage={uploadedImage} />
    </section>
  );
}

function AnalysisResult({ analysis, uploadedImage, onLegacyLookup, lookingUp }: {
  analysis: Analysis;
  uploadedImage: Blob;
  onLegacyLookup: () => void;
  lookingUp: boolean;
}) {
  const codes = analysis.qrTokens;
  return (
    <section aria-labelledby="trace-result-heading" className="@container border-t border-border">
      <div className="grid gap-4 px-4 py-5 wrap-anywhere sm:px-5">
        <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
        <TraceDetails log={analysis.session} recoveredCode={codes.length === 1 ? codes[0] : undefined}
          confidence={analysis.session ? "100%" : undefined} />
        {!analysis.session && (
          <p className="text-sm text-muted-foreground">
            {analysis.status === "CONFLICT" ? "Ảnh có nhiều mã phiên xung đột. Cần kiểm tra thủ công."
              : analysis.status === "NOT_DETECTED" ? "Chưa khôi phục được mã từ ảnh." : "Chưa xác minh được bản phân phối cho mã này."}
          </p>
        )}
        {analysis.status === "NOT_DETECTED" && (
          <Button variant="outline" size="sm" className="w-fit" onClick={onLegacyLookup} disabled={lookingUp}>
            Tra dấu nhận diện cũ
          </Button>
        )}
      </div>
      <PageComparison analysis={analysis} uploadedImage={uploadedImage} />
    </section>
  );
}

type CanaryCodeToken = {
  id: string;
  tokenPrefix: string;
  purpose: "READ" | "PREVIEW";
  issuedAt: string;
  book: { id: string; title: string };
  user: { id: string; email: string; fullName: string };
};

/**
 * Ảnh chụp bản đọc PDF đầy đủ hoặc Google Books không có QR/dấu ẩn, chỉ có mã CNR-xxxxxx in trên lớp phủ.
 * Nhập mã đọc được từ ảnh để tìm người đọc và mở dòng thời gian hành vi.
 */
function CanaryCodeLookup() {
  const [code, setCode] = useState("");
  const [tokens, setTokens] = useState<CanaryCodeToken[]>();
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const search = async (event: FormEvent) => {
    event.preventDefault();
    if (code.trim().length < 6) {
      setError("Nhập ít nhất 6 ký tự của mã, ví dụ CNR-Gk28xh.");
      return;
    }
    setBusy(true);
    setError("");
    try {
      const { data } = await apiClient.get<{ tokens: CanaryCodeToken[] }>("/admin/canary-tokens/lookup", {
        params: { value: code.trim() },
      });
      setTokens(data.tokens);
    } catch (requestError) {
      setTokens(undefined);
      setError(actionErrorMessage(requestError, "Không tra được mã canary"));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="border-t border-border px-4 py-5 sm:px-5" aria-labelledby="canary-code-heading">
      <h2 id="canary-code-heading" className="text-base font-semibold">Tra mã CNR trên ảnh</h2>
      <p className="mt-1 text-sm text-muted-foreground">
        Dùng khi ảnh chụp từ bản đọc PDF hoặc Google Books: các bản này chỉ có mã <span className="font-mono">CNR-xxxxxx</span> in
        trên trang, không có QR hay dấu ẩn.
      </p>
      <form className="mt-3 flex flex-wrap gap-2" onSubmit={event => void search(event)}>
        <input
          value={code}
          onChange={event => setCode(event.target.value)}
          placeholder="CNR-xxxxxx"
          aria-label="Mã CNR trên ảnh"
          className="h-9 w-56 rounded-md border border-input bg-background px-3 font-mono text-sm"
        />
        <Button type="submit" variant="outline" size="sm" disabled={busy}><Search aria-hidden="true" /> Tra mã</Button>
      </form>
      {error && <p className="mt-2 text-sm text-destructive" role="alert">{error}</p>}
      {tokens && tokens.length === 0 && <p className="mt-2 text-sm text-muted-foreground">Không có token nào khớp mã này.</p>}
      {tokens && tokens.length > 0 && (
        <ul className="mt-3 grid gap-2">
          {tokens.map(token => (
            <li key={token.id} className="rounded-md border border-border p-3 text-sm">
              <div className="font-medium">{token.user.fullName} <span className="font-normal text-muted-foreground">({token.user.email})</span></div>
              <div className="text-muted-foreground">
                {token.book.title} · {token.purpose === "READ" ? "Đọc đầy đủ" : "Xem trước"} · {new Date(token.issuedAt).toLocaleString("vi-VN")}
              </div>
              <div className="mt-1 flex gap-3">
                <Link className="text-primary underline" to={`/admin/canary?tokenId=${token.id}`}>Dòng thời gian canary</Link>
                <Link className="text-primary underline" to={`/admin/logs?tokenId=${token.id}`}>Phiên preview</Link>
              </div>
            </li>
          ))}
        </ul>
      )}
    </section>
  );
}

export default function PreviewLogsPage() {
  const [query] = useSearchParams();
  const linkedFingerprint = query.get("fingerprint") ?? "";
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [recent, setRecent] = useState<LogPage>();
  const [loading, setLoading] = useState(true);
  const [listError, setListError] = useState("");
  const [imageName, setImageName] = useState("");
  const [leakResult, setLeakResult] = useState<{ result: LeakResult; uploadedImage: Blob }>();
  const [checkingV6, setCheckingV6] = useState(false);
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [lookingUp, setLookingUp] = useState(false);
  const [lookupError, setLookupError] = useState("");
  const [match, setMatch] = useState<PreviewLog>();
  const [evidence, setEvidence] = useState<{ result: Analysis; uploadedImage: Blob; uploadId: string }>();
  const [dragging, setDragging] = useState(false);
  const [staged, setStaged] = useState<File | null>(null);
  const [stagedUrl, setStagedUrl] = useState("");
  const [draft, setDraft] = useState<Filters>(noFilters);
  const [applied, setApplied] = useState<Filters>(noFilters);
  const linkedTokenId = query.get("tokenId") ?? "";
  const [tokenSessions, setTokenSessions] = useState<PreviewLog[]>();

  useEffect(() => {
    if (!linkedTokenId) return;
    const request = new AbortController();
    apiClient.get<PreviewLog[]>(logPath + "/by-canary", { params: { tokenId: linkedTokenId }, signal: request.signal })
      .then(({ data }) => { if (!request.signal.aborted) setTokenSessions(data); })
      .catch(() => { if (!request.signal.aborted) setTokenSessions([]); });
    return () => request.abort();
  }, [linkedTokenId]);

  useEffect(() => {
    if (!/^[0-9a-f]{12}$/i.test(linkedFingerprint)) return;
    const request = new AbortController();
    apiClient.get<PreviewLog>(logPath + "/lookup", {
      params: { fingerprint: linkedFingerprint },
      signal: request.signal,
    }).then(({ data }) => {
      if (request.signal.aborted) return;
      setMatch(data);
      setLookupError("");
    }).catch(error => {
      if (!request.signal.aborted) setLookupError(actionErrorMessage(error, "Tra cứu thất bại. Vui lòng thử lại."));
    });
    return () => request.abort();
  }, [linkedFingerprint]);

  useEffect(() => {
    const request = new AbortController();
    apiClient.get<LogPage>(logPath, { params: filterParams(page, applied), signal: request.signal })
      .then(({ data }) => {
        if (request.signal.aborted) return;
        if (page > 0 && page >= data.page.totalPages) {
          setPage(Math.max(0, data.page.totalPages - 1));
          return;
        }
        setRecent(data);
        setListError("");
        setLoading(false);
      })
      .catch(error => {
        if (request.signal.aborted) return;
        setListError(listErrorMessage(error));
        setLoading(false);
      });
    return () => request.abort();
  }, [page, reload, applied]);

  const stageImage = useCallback((file: File) => {
    setStaged(file);
    setImageName(file.name);
    setMatch(undefined);
    setEvidence(undefined);
    setLeakResult(undefined);
    setLookupError("");
  }, []);

  useEffect(() => {
    if (!staged) { setStagedUrl(""); return; }
    const url = URL.createObjectURL(staged);
    setStagedUrl(url);
    return () => URL.revokeObjectURL(url);
  }, [staged]);

  const lookupImage = useCallback(async (file: File) => {
    if (lookingUp) return;
    setImageName(file.name);
    setMatch(undefined);
    setEvidence(undefined);
    setLeakResult(undefined);
    setLookupError("");
    setLookingUp(true);
    try {
      const upload = await prepareEvidence(file).catch(() => null);
      if (!upload) {
        setLookupError("Không đọc được ảnh này. Hãy kiểm tra tệp hoặc thử ảnh PNG, JPG hay WebP.");
        return;
      }
      const { data } = await apiClient.post<Analysis>(logPath + "/analyze-image", upload, {
        headers: { "Content-Type": upload.type },
      }).catch(error => {
        if (isAxiosError<{ code?: string }>(error) && error.response &&
            (error.response.status === 404 || error.response.status === 405) && !error.response.data?.code) {
          return { data: null };
        }
        throw error;
      });
      if (data?.session || data?.status === "CONFLICT") {
        setEvidence({ result: data, uploadedImage: upload, uploadId: data.analysisId });
      } else if (data) {
        setCheckingV6(true);
        const { data: checked } = await apiClient.post<LeakResult>(logPath + "/check-leak", upload, {
          headers: { "Content-Type": upload.type },
          timeout: 1_050_000,
        });
        setLeakResult({ result: checked, uploadedImage: upload });
      } else {
        setMatch(await lookupLegacyImage(upload));
      }
    } catch (error) {
      setLookupError(actionErrorMessage(error, "Tra cứu thất bại. Vui lòng thử lại."));
    } finally {
      setCheckingV6(false);
      setLookingUp(false);
    }
  }, [lookingUp]);

  useEffect(() => {
    if (!staged || lookingUp) return;
    function confirmWithEnter(event: KeyboardEvent) {
      const target = event.target;
      const typing = target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement
        || target instanceof HTMLSelectElement || target instanceof HTMLButtonElement;
      if (event.key === "Enter" && !typing && staged) void lookupImage(staged);
    }
    window.addEventListener("keydown", confirmWithEnter);
    return () => window.removeEventListener("keydown", confirmWithEnter);
  }, [staged, lookingUp, lookupImage]);

  useEffect(() => {
    function pasteImage(event: ClipboardEvent) {
      const data = event.clipboardData;
      if (!data) return;
      const target = event.target;
      if (target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement) {
        // Cho phép dán chữ bình thường vào ô nhập; chỉ chặn khi clipboard có ảnh.
        if (!Array.from(data.items).some(item => item.type.startsWith("image/"))) return;
      }
      // Ảnh chụp màn hình thường có trong items nhưng không có trong files.
      const file = Array.from(data.files).find(item => item.type.startsWith("image/"))
        ?? Array.from(data.items).filter(item => item.kind === "file" && item.type.startsWith("image/"))
          .map(item => item.getAsFile()).find((item): item is File => item !== null);
      if (!file) return;
      event.preventDefault();
      stageImage(file.name ? file : new File([file], `clipboard-${Date.now()}.png`, { type: file.type }));
    }

    window.addEventListener("paste", pasteImage);
    return () => window.removeEventListener("paste", pasteImage);
  }, []);

  async function pasteFromClipboard() {
    try {
      for (const item of await navigator.clipboard.read()) {
        const type = item.types.find(value => value.startsWith("image/"));
        if (!type) continue;
        const blob = await item.getType(type);
        stageImage(new File([blob], `clipboard-${Date.now()}.png`, { type }));
        return;
      }
      setLookupError("Clipboard chưa có ảnh. Hãy chụp hoặc sao chép ảnh rồi thử lại.");
    } catch {
      setLookupError("Trình duyệt không cho đọc clipboard. Hãy bấm vào trang rồi dán bằng Ctrl+V.");
    }
  }

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setLoading(true);
    setPage(0);
    setApplied({ ...draft });
  }

  function clearFilters() {
    setLoading(true);
    setPage(0);
    setDraft(noFilters);
    setApplied(noFilters);
  }

  function changePage(next: number) {
    setLoading(true);
    setPage(next);
  }

  async function lookupLegacyEvidence(uploadedImage: Blob) {
    setLookingUp(true);
    setLookupError("");
    try {
      setMatch(await lookupLegacyImage(uploadedImage));
      setEvidence(undefined);
    } catch (error) {
      setLookupError(actionErrorMessage(error, "Không tìm được dấu nhận diện cũ."));
    } finally {
      setLookingUp(false);
    }
  }

  return (
    <div className="mx-auto grid max-w-7xl gap-5">
      <section className="overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="preview-lookup-heading">
        <div className="border-b border-border p-4 sm:p-5">
          <h1 id="preview-lookup-heading" className="text-xl font-semibold tracking-tight">Kiểm tra leak</h1>
          <p className="mt-1 text-sm text-muted-foreground">Hệ thống đọc QR trước. Nếu QR chưa xác định được phiên, hệ thống tự tìm trang và kiểm tra fingerprint V6.</p>
        </div>
        <div className="grid gap-5 p-4 sm:p-5">
          <div className="grid min-w-0 gap-2">
            <span id="preview-image-label" className="text-sm font-medium">Ảnh tra cứu</span>
            <div className="flex flex-wrap items-center gap-2">
              <input ref={fileInputRef} aria-labelledby="preview-image-label" type="file" accept="image/*,.png,.jpg,.jpeg,.webp,.gif,.bmp,.avif" hidden
                onChange={event => {
                  const selected = event.currentTarget.files?.[0];
                  event.currentTarget.value = "";
                  if (selected) stageImage(selected);
                }} />
              <div
                onDragOver={event => { event.preventDefault(); setDragging(true); }}
                onDragLeave={() => setDragging(false)}
                onDrop={event => {
                  event.preventDefault();
                  setDragging(false);
                  const dropped = Array.from(event.dataTransfer.files).find(item => item.type.startsWith("image/"));
                  if (dropped) stageImage(dropped);
                  else setLookupError("Chỉ nhận tệp ảnh (PNG, JPG, WebP…).");
                }}
                className={`flex min-h-24 min-w-0 flex-1 flex-col items-center justify-center gap-2 rounded-lg border border-dashed px-3 py-3 text-center text-sm ${
                  dragging ? "border-primary bg-primary/5" : "border-input bg-background"}`}>
                <span className="text-muted-foreground">Kéo thả ảnh vào đây, dán bằng Ctrl+V, hoặc</span>
                <span className="flex flex-wrap items-center justify-center gap-2">
                  <Button type="button" variant="outline" size="sm" disabled={lookingUp} onClick={() => fileInputRef.current?.click()}>
                    Chọn ảnh
                  </Button>
                  <Button type="button" variant="outline" size="sm" disabled={lookingUp} onClick={() => void pasteFromClipboard()}>
                    Dán từ clipboard
                  </Button>
                </span>
                {staged && stagedUrl && (
                  <div className="grid w-full justify-items-center gap-2 border-t border-border pt-3">
                    <img src={stagedUrl} alt="Ảnh sắp tra cứu" className="max-h-48 max-w-full rounded border border-border object-contain" />
                    <span className="min-w-0 max-w-full truncate text-sm text-muted-foreground" title={imageName}>{imageName}</span>
                    <span className="flex flex-wrap justify-center gap-2">
                      <Button type="button" size="sm" disabled={lookingUp}
                        onClick={() => { void lookupImage(staged); }}>
                        <Search aria-hidden="true" /> Tra cứu ảnh này
                      </Button>
                      <Button type="button" variant="outline" size="sm" disabled={lookingUp}
                        onClick={() => { setStaged(null); setImageName(""); }}>
                        Bỏ ảnh
                      </Button>
                    </span>
                  </div>
                )}
              </div>
            </div>
          </div>
        </div>
        {lookingUp && <p className="px-5 pb-4 text-sm text-muted-foreground" role="status">
          {checkingV6 ? "Đang kiểm tra phiên V6. Chấm fingerprint có thể mất vài phút." : "Đang tra cứu…"}
        </p>}
        {lookupError && <p className="px-5 pb-4 text-sm text-destructive" role="alert">{lookupError}</p>}
        <CanaryCodeLookup />
        {leakResult && <LeakTraceResult result={leakResult.result} uploadedImage={leakResult.uploadedImage} />}
        {match && <section aria-labelledby="trace-result-heading" className="@container grid gap-4 border-t border-border px-4 py-5 wrap-anywhere sm:px-5">
          <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
          <TraceDetails log={match} />
        </section>}
        {evidence && <>
          <AnalysisResult key={evidence.result.analysisId} analysis={evidence.result} uploadedImage={evidence.uploadedImage}
            lookingUp={lookingUp} onLegacyLookup={() => void lookupLegacyEvidence(evidence.uploadedImage)} />
        </>}
      </section>

      {linkedTokenId && tokenSessions && (
        <section className="min-w-0 overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="token-sessions-heading">
          <div className="p-4 sm:p-5">
            <h2 id="token-sessions-heading" className="font-semibold">Phiên preview của canary token</h2>
            <p className="mt-1 text-sm text-muted-foreground">
              <Link className="text-primary underline" to={`/admin/canary?tokenId=${linkedTokenId}`}>Xem bản ghi Canary</Link>
            </p>
          </div>
          {tokenSessions.length > 0 ? <LogTable logs={tokenSessions} label="Phiên preview của canary token" />
            : <p className="border-t border-border p-5 text-sm text-muted-foreground">Token này chưa có phiên preview trong 30 ngày qua.</p>}
        </section>
      )}

      <section className="min-w-0 overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="preview-recent-heading">
        <div className="flex flex-wrap items-center justify-between gap-3 p-4 sm:p-5">
          <div>
            <h2 id="preview-recent-heading" className="font-semibold">Phiên gần đây</h2>
            <p className="mt-1 text-sm text-muted-foreground">Phiên đọc thử trong 30 ngày qua.</p>
          </div>
          <Button type="button" variant="outline" disabled={loading} onClick={() => {
            setLoading(true);
            setReload(value => value + 1);
          }}><RefreshCw aria-hidden="true" /> Làm mới</Button>
        </div>
        <form className="flex flex-wrap items-end gap-3 border-t border-border px-4 pb-4 pt-4 sm:px-5" onSubmit={applyFilters}>
          <label className="grid min-w-48 flex-1 gap-1 text-sm font-medium">
            Từ khóa
            <input className={inputClass} value={draft.q} placeholder="Mã phiên, sách, người đọc, mã canary"
              onChange={event => setDraft({ ...draft, q: event.target.value })} />
          </label>
          <label className="grid gap-1 text-sm font-medium">
            Từ ngày
            <input type="date" className={inputClass} value={draft.from}
              onChange={event => setDraft({ ...draft, from: event.target.value })} />
          </label>
          <label className="grid gap-1 text-sm font-medium">
            Đến ngày
            <input type="date" className={inputClass} value={draft.to}
              onChange={event => setDraft({ ...draft, to: event.target.value })} />
          </label>
          <label className="grid gap-1 text-sm font-medium">
            Canary
            <select className={inputClass} value={draft.canary}
              onChange={event => setDraft({ ...draft, canary: event.target.value as Filters["canary"] })}>
              <option value="">Tất cả</option>
              <option value="true">Có canary</option>
              <option value="false">Không có canary</option>
            </select>
          </label>
          <Button type="submit" className="h-10 px-3"><Search aria-hidden="true" /> Lọc</Button>
          <Button type="button" variant="outline" className="h-10 px-3" onClick={clearFilters}>Xóa lọc</Button>
        </form>
        {loading ? <p className="p-5 text-sm text-muted-foreground" role="status">Đang tải nhật ký…</p>
          : listError ? (
            <div className="flex flex-wrap items-center gap-3 p-5">
              <p className="text-sm text-destructive" role="alert">{listError}</p>
              <Button variant="outline" onClick={() => { setLoading(true); setReload(value => value + 1); }}>Thử lại</Button>
            </div>
          ) : recent && recent.content.length > 0 ? (
            <>
              <LogTable logs={recent.content} label="Phiên đọc thử gần đây" />
              <nav aria-label="Phân trang nhật ký" className="flex flex-wrap items-center justify-end gap-3 p-4">
                <Button variant="outline" disabled={page === 0} onClick={() => changePage(page - 1)}>
                  <ChevronLeft aria-hidden="true" /> Trước
                </Button>
                <span className="text-sm tabular-nums text-muted-foreground">Trang {recent.page.number + 1} / {recent.page.totalPages}</span>
                <Button variant="outline" disabled={page + 1 >= recent.page.totalPages} onClick={() => changePage(page + 1)}>
                  Sau <ChevronRight aria-hidden="true" />
                </Button>
              </nav>
            </>
          ) : <p className="border-t border-border p-5 text-sm text-muted-foreground">
            {applied === noFilters ? "Chưa có phiên đọc thử." : "Không có phiên nào khớp bộ lọc."}
          </p>}
      </section>
    </div>
  );
}
