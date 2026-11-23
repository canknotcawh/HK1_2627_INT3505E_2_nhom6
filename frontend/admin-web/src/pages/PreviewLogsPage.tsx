import { useCallback, useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { Check, ChevronLeft, ChevronRight, RefreshCw, Search } from "lucide-react";
import { isAxiosError } from "axios";
import { Link } from "react-router-dom";
import { Button } from "../components/ui/button";
import apiClient from "../lib/api-client";
import { actionErrorMessage, listErrorMessage } from "../lib/http-errors";

type PreviewLog = {
  fingerprint: string;
  bookId: string;
  bookTitle: string;
  userId: string | null;
  readerName: string | null;
  createdAt: string;
  expiresAt: string;
  pageNumbers?: number[];
};

type Region = {
  x: number;
  y: number;
  width: number;
  height: number;
  fingerprint: string | null;
  pageNumber: number | null;
  correctedCodewords: number | null;
};

type Alignment = { pageNumber: number; x: number; y: number };

type Analysis = {
  analysisId: string;
  status: "MATCH" | "QR_ONLY" | "DWT_ONLY" | "CONFLICT" | "NOT_DETECTED";
  qrTokens: string[];
  dwtTokens: string[];
  qrRegions: Region[];
  dwtRegions: Region[];
  dwtChecked: number;
  dwtStatus: "CHECKED" | "SKIPPED_QR_MATCH" | "NOT_CONFIGURED";
  session: PreviewLog | null;
  distributions: {
    id: string;
    canonicalImageId: string;
    pageNumber: number;
    canonicalVersion: string;
    algorithmVersion: string;
    configVersion: string;
  }[];
  alignment: Alignment | null;
};

type ComparisonMode = "side-by-side" | "overlay" | "difference";

type LogPage = {
  content: PreviewLog[];
  page: { number: number; totalPages: number };
};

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
            <th scope="col" className="px-4 py-3 font-medium">Thời điểm mở</th>
            <th scope="col" className="px-4 py-3 font-medium">Hết hạn đọc</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-border">
          {logs.map(log => (
            <tr key={log.fingerprint}>
              <th scope="row" className="min-w-40 px-4 py-3 font-medium">{log.bookTitle}</th>
              <td className="whitespace-nowrap px-4 py-3 font-mono text-xs">{log.fingerprint}</td>
              <td className="min-w-32 px-4 py-3"><ReaderName log={log} /></td>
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

function EvidenceCanvas({ suspect, original, alignment, mode, qr, dwt }: {
  suspect: Blob;
  original?: Blob;
  alignment?: Alignment;
  mode: ComparisonMode;
  qr: Region[];
  dwt: Region[];
}) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    async function draw() {
      const bitmap = await createImageBitmap(suspect, { imageOrientation: "none" });
      let reference: ImageBitmap | undefined;
      try {
        if (original && alignment && mode !== "side-by-side") reference = await createImageBitmap(original);
        const canvas = canvasRef.current;
        if (!canvas || cancelled) return;
        canvas.width = reference && alignment ? Math.min(bitmap.width, reference.width - alignment.x) : bitmap.width;
        canvas.height = reference && alignment ? Math.min(bitmap.height, reference.height - alignment.y) : bitmap.height;
        const context = canvas.getContext("2d", { willReadFrequently: mode === "difference" });
        if (!context) throw new Error("Canvas unavailable");
        context.drawImage(bitmap, 0, 0);
        if (reference && alignment) {
          const { width, height } = canvas;
          const source = mode === "difference" ? context.getImageData(0, 0, width, height) : undefined;
          context.globalAlpha = mode === "overlay" ? 0.5 : 1;
          context.drawImage(reference, alignment.x, alignment.y, width, height, 0, 0, width, height);
          context.globalAlpha = 1;
          if (source) {
            const canonical = context.getImageData(0, 0, width, height);
            for (let i = 0; i < canonical.data.length; i += 4) {
              for (let channel = 0; channel < 3; channel++) {
                canonical.data[i + channel] = 12 * Math.abs(canonical.data[i + channel] - source.data[i + channel]);
              }
            }
            context.putImageData(canonical, 0, 0);
          }
        }
        context.lineWidth = Math.max(1, canvas.width / 500);
        for (const [regions, recovered, detected] of [[dwt, "#15803d", "#64748b"], [qr, "#2563eb", "#d97706"]] as const) {
          for (const region of regions) {
            context.strokeStyle = region.fingerprint ? recovered : detected;
            context.setLineDash(region.fingerprint ? [] : [5, 5]);
            context.strokeRect(region.x, region.y, region.width, region.height);
          }
        }
      } finally {
        bitmap.close();
        reference?.close();
      }
    }
    void draw().catch(() => { if (!cancelled) setFailed(true); });
    return () => { cancelled = true; };
  }, [suspect, original, alignment, mode, qr, dwt]);

  if (failed) return <ComparisonImage image={suspect} label="Ảnh nghi vấn" />;
  return <canvas ref={canvasRef} role="img" aria-label="Ảnh nghi vấn và các vùng watermark" className="block max-h-[70vh] max-w-full rounded-lg border border-border bg-muted/30 object-contain" />;
}

function PageComparison({ analysis, uploadedImage }: { analysis: Analysis; uploadedImage: Blob }) {
  const log = analysis.session;
  const pages = log?.pageNumbers ?? [];
  const [pageNumber, setPageNumber] = useState<number | undefined>(pages[0]);
  const [original, setOriginal] = useState<{ pageNumber: number; image?: Blob }>();
  const [mode, setMode] = useState<ComparisonMode>("side-by-side");
  const [showQr, setShowQr] = useState(true);
  const [showDwt, setShowDwt] = useState(true);
  const fingerprint = log?.fingerprint;
  const currentOriginal = original?.pageNumber === pageNumber ? original : undefined;
  const alignment = analysis.alignment && analysis.alignment.pageNumber === pageNumber && currentOriginal?.image
    ? analysis.alignment : undefined;
  const view = alignment ? mode : "side-by-side";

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
        {pages.length > 1 && (
          <select aria-label="Chọn trang đối chứng" value={pageNumber} className="rounded-md border border-input bg-background px-2 py-1 text-sm"
            onChange={event => { setOriginal(undefined); setMode("side-by-side"); setPageNumber(Number(event.target.value)); }}>
            {pages.map(number => <option key={number} value={number}>Trang {number}</option>)}
          </select>
        )}
      </div>
      <div className="flex flex-wrap items-center gap-x-4 gap-y-2 text-xs">
        <label className="flex items-center gap-1.5"><input type="checkbox" checked={showQr} onChange={event => setShowQr(event.target.checked)} /> QR (xanh dương: đã đọc, cam: phát hiện)</label>
        <label className="flex items-center gap-1.5"><input type="checkbox" checked={showDwt} onChange={event => setShowDwt(event.target.checked)} /> DWT (xanh lá: đã đọc, xám: đã kiểm tra)</label>
        {alignment && (
          <select aria-label="Chế độ đối chứng" value={view} className="rounded-md border border-input bg-background px-2 py-1"
            onChange={event => setMode(event.target.value as ComparisonMode)}>
            <option value="side-by-side">Cạnh nhau</option>
            <option value="overlay">Chồng ảnh 50%</option>
            <option value="difference">Bản đồ sai khác (×12)</option>
          </select>
        )}
      </div>
      <div className={view === "side-by-side" ? "grid items-start gap-4 @min-[32rem]:grid-cols-2" : "grid gap-4"}>
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">{view === "overlay" ? "Ảnh chồng đã căn chỉnh" : view === "difference" ? "Chênh lệch tuyệt đối theo kênh RGB ×12" : "Ảnh nghi vấn"}</figcaption>
          <EvidenceCanvas suspect={uploadedImage} original={currentOriginal?.image} alignment={alignment} mode={view}
            qr={showQr ? analysis.qrRegions : emptyRegions} dwt={showDwt ? analysis.dwtRegions : emptyRegions} />
        </figure>
        {view === "side-by-side" && <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">Ảnh Canonical</figcaption>
          {pageNumber === undefined ? <p className="text-sm text-muted-foreground">Chưa xác định được trang gốc.</p>
            : currentOriginal?.image ? <ComparisonImage image={currentOriginal.image} label={`Ảnh gốc trang ${pageNumber}`} />
              : currentOriginal ? <p className="text-sm text-destructive" role="alert">Không tải được ảnh gốc của trang này.</p>
                : <p className="text-sm text-muted-foreground" role="status">Đang tải ảnh gốc…</p>}
        </figure>}
      </div>
    </div>
  );
}

const emptyRegions: Region[] = [];

function SessionDetails({ log }: { log: PreviewLog }) {
  const pages = log.pageNumbers ?? [];
  return (
    <dl className="grid gap-x-3 gap-y-1 text-sm @min-[24rem]:grid-cols-[auto_minmax(0,1fr)]">
      <dt className="text-muted-foreground">Mã phiên</dt><dd className="font-mono">{log.fingerprint}</dd>
      <dt className="text-muted-foreground">Sách</dt><dd>{log.bookTitle}</dd>
      <dt className="text-muted-foreground">Người đọc</dt><dd><ReaderName log={log} /></dd>
      <dt className="text-muted-foreground">Thời điểm mở</dt><dd>{dateTime.format(new Date(log.createdAt))}</dd>
      <dt className="text-muted-foreground">Trang khớp</dt><dd>{pages.length ? pages.join(", ") : "—"}</dd>
    </dl>
  );
}

function AnalysisResult({ analysis, uploadedImage, onLegacyLookup, lookingUp }: {
  analysis: Analysis;
  uploadedImage: Blob;
  onLegacyLookup: () => void;
  lookingUp: boolean;
}) {
  const qrDecoded = analysis.qrRegions.filter(region => region.fingerprint).length;
  const dwtDecoded = analysis.dwtRegions.filter(region => region.fingerprint).length;
  return (
    <section aria-labelledby="trace-result-heading" className="@container border-t border-border">
      <div className="grid gap-4 px-4 py-5 wrap-anywhere sm:px-5">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
          <span className={`rounded-full px-2.5 py-1 font-mono text-xs font-medium ${analysis.status === "CONFLICT" ? "bg-destructive/10 text-destructive" : "bg-muted"}`}>
            {analysis.status}
          </span>
        </div>
        <dl className="grid gap-4 text-sm @min-[24rem]:grid-cols-2">
          <div>
            <dt className="font-medium">QR</dt>
            <dd className="font-mono">{analysis.qrTokens.join(", ") || "—"}</dd>
            <dd className="text-muted-foreground">{qrDecoded}/{analysis.qrRegions.length} vùng phát hiện giải mã được</dd>
          </div>
          <div>
            <dt className="font-medium">DWT</dt>
            <dd className="font-mono">{analysis.dwtTokens.join(", ") || "—"}</dd>
            <dd className="text-muted-foreground">
              {analysis.dwtStatus === "SKIPPED_QR_MATCH" ? "Đã bỏ qua vì QR xác minh được phiên."
                : analysis.dwtStatus === "NOT_CONFIGURED" ? "Backend chưa cấu hình DWT."
                  : `${dwtDecoded} vùng khôi phục / ${analysis.dwtChecked.toLocaleString("vi-VN")} vị trí đã kiểm tra`}
            </dd>
          </div>
        </dl>
        {analysis.session ? <SessionDetails log={analysis.session} /> : (
          <p className="text-sm text-muted-foreground">
            {analysis.status === "CONFLICT" ? "Các lớp trả về mã khác nhau. Cần kiểm tra thủ công."
              : analysis.status === "NOT_DETECTED" ? "Chưa khôi phục được mã từ ảnh." : "Chưa xác minh được bản phân phối cho mã này."}
          </p>
        )}
        {analysis.status === "NOT_DETECTED" && (
          <Button variant="outline" size="sm" className="w-fit" onClick={onLegacyLookup} disabled={lookingUp}>
            Tra dấu nhận diện cũ
          </Button>
        )}
        {analysis.distributions.length > 0 && (
          <ul className="grid gap-1 text-xs text-muted-foreground">
            {analysis.distributions.map(distribution => (
              <li key={distribution.id}>
                <details>
                  <summary className="cursor-pointer">Trang {distribution.pageNumber} · {distribution.algorithmVersion} · Bản phân phối <span className="font-mono">{distribution.id}</span></summary>
                  <dl className="mt-1 grid gap-x-3 gap-y-1 @min-[28rem]:grid-cols-[auto_minmax(0,1fr)]">
                    <dt>Ảnh Canonical</dt><dd className="font-mono">{distribution.canonicalImageId}</dd>
                    <dt>Phiên bản Canonical</dt><dd className="font-mono">{distribution.canonicalVersion}</dd>
                    <dt>Cấu hình nhúng</dt><dd className="font-mono">{distribution.configVersion}</dd>
                  </dl>
                </details>
              </li>
            ))}
          </ul>
        )}
        <p className="text-xs text-muted-foreground">Mã phân tích <span className="font-mono">{analysis.analysisId}</span></p>
      </div>
      <PageComparison analysis={analysis} uploadedImage={uploadedImage} />
    </section>
  );
}

export default function PreviewLogsPage() {
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [recent, setRecent] = useState<LogPage>();
  const [loading, setLoading] = useState(true);
  const [listError, setListError] = useState("");
  const [fingerprint, setFingerprint] = useState("");
  const [imageName, setImageName] = useState("");
  const [referenceCode, setReferenceCode] = useState("");
  const [referencePage, setReferencePage] = useState("");
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [lookingUp, setLookingUp] = useState(false);
  const [lookupError, setLookupError] = useState("");
  const [match, setMatch] = useState<PreviewLog>();
  const [evidence, setEvidence] = useState<{ result: Analysis; uploadedImage: Blob }>();

  useEffect(() => {
    const request = new AbortController();
    apiClient.get<LogPage>(logPath, { params: { page }, signal: request.signal })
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
  }, [page, reload]);

  async function lookupCode(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (lookingUp) return;
    setMatch(undefined);
    setEvidence(undefined);
    setLookupError("");
    const code = fingerprint.trim();
    if (!/^[0-9a-f]{12}$/i.test(code)) {
      setLookupError("Mã phiên phải gồm 12 ký tự hex (0–9, a–f).");
      return;
    }
    setLookingUp(true);
    try {
      const { data } = await apiClient.get<PreviewLog>(logPath + "/lookup", { params: { fingerprint: code } });
      setMatch(data);
    } catch (error) {
      setLookupError(actionErrorMessage(error, "Tra cứu thất bại. Vui lòng thử lại."));
    } finally {
      setLookingUp(false);
    }
  }

  const lookupImage = useCallback(async (file: File) => {
    if (lookingUp) return;
    setImageName(file.name);
    setMatch(undefined);
    setEvidence(undefined);
    setLookupError("");
    const reference = referenceCode.trim();
    if ((reference || referencePage)
      && (!/^[0-9a-f]{12}$/i.test(reference) || !/^\d+$/.test(referencePage) || Number(referencePage) < 1)) {
      setLookupError("Nhập mã phiên gồm 12 ký tự hex và số trang đối chứng hợp lệ.");
      return;
    }

    setLookingUp(true);
    try {
      const upload = await prepareEvidence(file).catch(() => null);
      if (!upload) {
        setLookupError("Không đọc được ảnh này. Hãy kiểm tra tệp hoặc thử ảnh PNG, JPG hay WebP.");
        return;
      }
      const { data } = await apiClient.post<Analysis>(logPath + "/analyze-image", upload, {
        headers: { "Content-Type": upload.type },
        params: reference ? { referenceFingerprint: reference, referencePage } : undefined,
      }).catch(error => {
        if (isAxiosError<{ code?: string }>(error) && error.response &&
            (error.response.status === 404 || error.response.status === 405) && !error.response.data?.code) {
          return { data: null };
        }
        throw error;
      });
      if (data) setEvidence({ result: data, uploadedImage: upload });
      else setMatch(await lookupLegacyImage(upload));
    } catch (error) {
      setLookupError(actionErrorMessage(error, "Tra cứu thất bại. Vui lòng thử lại."));
    } finally {
      setLookingUp(false);
    }
  }, [lookingUp, referenceCode, referencePage]);

  useEffect(() => {
    function pasteImage(event: ClipboardEvent) {
      const file = Array.from(event.clipboardData?.files ?? []).find(item => item.type.startsWith("image/"));
      if (!file) return;
      event.preventDefault();
      void lookupImage(file);
    }

    window.addEventListener("paste", pasteImage);
    return () => window.removeEventListener("paste", pasteImage);
  }, [lookupImage]);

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
          <h1 id="preview-lookup-heading" className="text-xl font-semibold tracking-tight">Nhật ký đọc thử</h1>
          <p className="mt-1 text-sm text-muted-foreground">Tra cứu bằng mã phiên hoặc ảnh có dấu nhận diện. Hỗ trợ PNG, JPG, WebP và các định dạng ảnh mà trình duyệt đọc được.</p>
        </div>
        <div className="grid gap-5 p-4 sm:p-5 xl:grid-cols-2">
          <form className="grid min-w-0 gap-2" onSubmit={event => void lookupCode(event)}>
            <label htmlFor="preview-fingerprint" className="text-sm font-medium">Mã phiên</label>
            <div className="flex flex-wrap gap-2">
              <input id="preview-fingerprint" className={`${inputClass} font-mono`} value={fingerprint} spellCheck={false}
                autoComplete="off" placeholder="12 ký tự hex" onChange={event => setFingerprint(event.target.value)} />
              <Button type="submit" className="h-10 px-3" disabled={lookingUp || !fingerprint.trim()}>
                <Search aria-hidden="true" /> Tra theo mã
              </Button>
            </div>
          </form>
          <div className="grid min-w-0 gap-2">
            <span id="preview-image-label" className="text-sm font-medium">Ảnh tra cứu</span>
            <div className="flex flex-wrap items-center gap-2">
              <input ref={fileInputRef} aria-labelledby="preview-image-label" type="file" accept="image/*,.png,.jpg,.jpeg,.webp,.gif,.bmp,.avif" hidden
                onChange={event => {
                  const selected = event.currentTarget.files?.[0];
                  event.currentTarget.value = "";
                  if (selected) void lookupImage(selected);
                }} />
              <div className="flex min-h-10 min-w-0 flex-1 flex-wrap items-center gap-x-2 gap-y-1 rounded-lg border border-input bg-background px-2 py-1 text-sm">
                <Button type="button" variant="outline" size="sm" disabled={lookingUp} onClick={() => fileInputRef.current?.click()}>
                  Chọn ảnh
                </Button>
                <span className="whitespace-nowrap text-muted-foreground">hoặc dán ảnh (Ctrl+V)</span>
                <span className="min-w-0 max-w-full truncate" title={imageName} aria-live="polite">
                  {imageName}
                </span>
              </div>
            </div>
            <details className="text-sm text-muted-foreground">
              <summary className="cursor-pointer">Chỉ định ảnh đối chứng (tùy chọn)</summary>
              <div className="mt-2 flex flex-wrap gap-2">
                <input aria-label="Mã phiên đối chứng" value={referenceCode} onChange={event => setReferenceCode(event.target.value)}
                  className={`${inputClass} font-mono`} placeholder="Mã phiên" maxLength={12} />
                <input aria-label="Số trang đối chứng" type="number" value={referencePage} onChange={event => setReferencePage(event.target.value)}
                  className="h-10 w-24 rounded-lg border border-input bg-background px-3" placeholder="Trang" min={1} max={2147483647} />
              </div>
            </details>
          </div>
        </div>
        {lookingUp && <p className="px-5 pb-4 text-sm text-muted-foreground" role="status">Đang tra cứu…</p>}
        {lookupError && <p className="px-5 pb-4 text-sm text-destructive" role="alert">{lookupError}</p>}
        {match && <section aria-label="Kết quả tra mã phiên" className="@container grid gap-3 border-t border-border px-4 py-5 sm:px-5">
          <h2 className="flex items-center gap-1.5 text-sm font-semibold"><Check className="size-4" aria-hidden="true" /> Khớp mã phiên</h2>
          <SessionDetails log={match} />
        </section>}
        {evidence && <AnalysisResult key={evidence.result.analysisId} analysis={evidence.result} uploadedImage={evidence.uploadedImage}
          lookingUp={lookingUp} onLegacyLookup={() => void lookupLegacyEvidence(evidence.uploadedImage)} />}
      </section>

      <section className="min-w-0 overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="preview-recent-heading">
        <div className="flex flex-wrap items-center justify-between gap-3 p-4 sm:p-5">
          <div>
            <h2 id="preview-recent-heading" className="font-semibold">Phiên gần đây</h2>
            <p className="mt-1 text-sm text-muted-foreground">Phiên PDF trong 30 ngày qua.</p>
          </div>
          <Button type="button" variant="outline" disabled={loading} onClick={() => {
            setLoading(true);
            setReload(value => value + 1);
          }}><RefreshCw aria-hidden="true" /> Làm mới</Button>
        </div>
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
          ) : <p className="border-t border-border p-5 text-sm text-muted-foreground">Chưa có phiên đọc thử PDF.</p>}
      </section>
    </div>
  );
}
