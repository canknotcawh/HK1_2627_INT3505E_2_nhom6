import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import { Button, buttonVariants } from "../../components/ui/button";
import apiClient from "../../lib/api-client";
import { LeakPageComparison, PageComparison } from "./Comparisons";
import { ReaderName } from "./ReaderName";
import { SuspectRanking } from "./SuspectRanking";
import { dateTime, leakStatus, logPath, negativeColor, positiveColor } from "./types";
import type { Analysis, LeakResult, PreviewLog } from "./types";

const resultSection = "@container grid gap-4 border-t border-border px-4 py-5 wrap-anywhere sm:px-5";

/** Dải liên kết sang hồ sơ hành vi: điểm nối từ kết quả đọc ảnh sang trang theo dõi bản đọc. */
function BehaviourLinks({ log }: { log: PreviewLog }) {
  if (!log.canaryTokenId) return null;
  return (
    <div className="flex flex-wrap items-center gap-2 rounded-lg border border-primary/30 bg-primary/5 p-3 text-sm">
      <span>Phiên này gắn với canary <span className="font-mono">{log.canaryCode ?? ""}</span>.</span>
      <Link className={buttonVariants({ size: "sm" })} to={`/admin/canary?tokenId=${log.canaryTokenId}`}>
        Xem hồ sơ hành vi của người đọc
      </Link>
    </div>
  );
}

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
              <dt className="text-muted-foreground">Thời gian mở</dt><dd>{dateTime.format(new Date(log.createdAt))}</dd>
            </>}
          </dl>
        </div>
      )}
      {log && <BehaviourLinks log={log} />}
    </>
  );
}

/** Kết quả khi QR không xác định được phiên và hệ thống chấm fingerprint V6. */
export function LeakTraceResult({ result, uploadedImage }: { result: LeakResult; uploadedImage: Blob }) {
  const [log, setLog] = useState<PreviewLog | null>(null);
  const top = result.top1;
  const cosine = top ? result.scores?.[top] : undefined;
  const negative = cosine != null && cosine < 0;
  const confirmed = !negative && (result.status === "above_test_thresholds" || result.status === "qr_match");
  const cosineColor = negative ? negativeColor : confirmed && cosine != null && cosine > 0 ? positiveColor : "";
  const status = negative ? "Không đủ để kết luận" : leakStatus[result.status] ?? result.status;
  const verifiedLog = confirmed && log?.fingerprint === top ? log : null;

  useEffect(() => {
    if (!confirmed || !top) return;
    const request = new AbortController();
    apiClient.get<PreviewLog>(logPath + "/lookup", { params: { fingerprint: top }, signal: request.signal })
      .then(({ data }) => { if (!request.signal.aborted) setLog(data); })
      .catch(() => { /* Kết quả dò vẫn dùng được khi không có nhật ký đọc. */ });
    return () => request.abort();
  }, [confirmed, top]);

  // Điểm fingerprint âm = không đọc được mã người đọc trên ảnh. Việc nhận dạng trang là bước riêng: có căn
  // chỉnh được vào một trang của sách (coverage) thì vẫn biết sách và trang, chỉ chưa biết người đọc.
  // Khi đó ẩn mọi con số fingerprint (cosine, z) vì chúng mâu thuẫn với kết quả trang và không giúp người xem.
  if (negative) {
    const pageIdentified = !!result.bookId && result.pageNumber != null && !!result.coverage;
    if (!pageIdentified) {
      return (
        <section aria-labelledby="trace-result-heading" className={resultSection}>
          <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
          <p role="status" className="rounded-lg bg-amber-50 p-3 text-sm text-amber-900">
            <strong>Không xác định được ảnh này.</strong> Ảnh không khớp trang nào trong dữ liệu nhận dạng, nên chưa biết đây là sách nào hay của ai.
            Nếu đọc được mã <span className="font-mono">CNR-xxxxxx</span> trên ảnh, nhập ở ô <strong>Tra mã CNR trên ảnh</strong>.
            Nếu sách chưa có trong chỉ mục, nạp PDF của sách vào chỉ mục nhận dạng trang rồi thử lại.
          </p>
        </section>
      );
    }
    return (
      <section aria-labelledby="trace-result-heading" className={resultSection}>
        <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
        <TraceDetails log={null} hideCode confidence="Đã xác định sách và trang; chưa xác định người đọc"
          confidenceColor="text-amber-700" pageNumber={result.pageNumber} bookTitle={result.bookTitle} />
        <p className="text-sm text-muted-foreground">
          Không đọc được mã người đọc trên ảnh (không có QR, dấu nhận diện quá mờ), nên chưa biết ai đã chụp. Hãy xếp hạng nghi vấn theo hành vi bên dưới.
        </p>
        <LeakPageComparison result={result} uploadedImage={uploadedImage} />
        <SuspectRanking bookId={result.bookId!} bookTitle={result.bookTitle} pageNumber={result.pageNumber} />
      </section>
    );
  }

  return (
    <section aria-labelledby="trace-result-heading" className={resultSection}>
      <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
      <TraceDetails log={verifiedLog} recoveredCode={negative ? undefined : top}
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
      {result.bookId && <SuspectRanking bookId={result.bookId} bookTitle={result.bookTitle ?? verifiedLog?.bookTitle}
        directMatchTokenId={verifiedLog?.canaryTokenId} sessionFound={verifiedLog !== null}
        pageNumber={confirmed ? result.pageNumber : undefined} />}
    </section>
  );
}

/** Kết quả khi đọc được mã QR trên ảnh. */
export function AnalysisResult({ analysis, uploadedImage, onLegacyLookup, lookingUp }: {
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
      {analysis.session && (
        <div className="px-4 py-5 sm:px-5">
          <SuspectRanking bookId={analysis.session.bookId} bookTitle={analysis.session.bookTitle}
            directMatchTokenId={analysis.session.canaryTokenId} sessionFound />
        </div>
      )}
    </section>
  );
}

/** Kết quả tra bằng dấu nhận diện cũ: chỉ có thông tin phiên. */
export function LegacyTraceResult({ log }: { log: PreviewLog }) {
  return (
    <section aria-labelledby="trace-result-heading" className={resultSection}>
      <h2 id="trace-result-heading" className="text-base font-semibold">Kết quả truy vết</h2>
      <TraceDetails log={log} />
      <SuspectRanking bookId={log.bookId} bookTitle={log.bookTitle} directMatchTokenId={log.canaryTokenId} sessionFound />
    </section>
  );
}
