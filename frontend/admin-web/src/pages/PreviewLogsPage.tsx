import { useEffect } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { LeakFlowSteps } from "../components/canary/LeakFlowSteps";
import { CanaryCodeLookup } from "./leak/CanaryCodeLookup";
import { ImageDropzone } from "./leak/ImageDropzone";
import { InvestigationHistory } from "./leak/InvestigationHistory";
import { LinkedFingerprint, TokenSessions } from "./leak/LinkedLookups";
import { RecentSessions } from "./leak/RecentSessions";
import { AnalysisResult, LeakTraceResult, LegacyTraceResult } from "./leak/TraceResults";
import { useImageLookup } from "./leak/useImageLookup";
import { WatermarkReader } from "./leak/WatermarkReader";
import { fetchComplaintImage } from "../lib/complaints";

const showWatermarkReader = import.meta.env.VITE_SHOW_WATERMARK_READER === "true";

/** Truy vết rò rỉ: từ ảnh bị lộ (QR, V6 hoặc mã CNR) đến người đọc và hồ sơ hành vi của họ. */
export default function PreviewLogsPage() {
  const [query] = useSearchParams();
  const linkedFingerprint = query.get("fingerprint") ?? "";
  const linkedTokenId = query.get("tokenId") ?? "";
  const complaintId = query.get("complaintId");
  const lookup = useImageLookup();
  const { evidence, leak, match, error, lookingUp, stageImage, setError } = lookup;

  // Mở từ một khiếu nại: nạp sẵn ảnh bằng chứng của độc giả để admin chỉ việc bấm tra cứu.
  useEffect(() => {
    if (!complaintId) return;
    const request = new AbortController();
    fetchComplaintImage(complaintId, request.signal)
      .then((blob) => stageImage(new File([blob], `complaint-${complaintId}.${blob.type.split("/")[1] ?? "png"}`, { type: blob.type })))
      .catch(() => { if (!request.signal.aborted) setError("Không tải được ảnh của khiếu nại này."); });
    return () => request.abort();
  }, [complaintId, stageImage, setError]);

  const hasResult = !!(leak || match || evidence);

  return (
    <div className="mx-auto grid max-w-7xl gap-5">
      <LeakFlowSteps current={hasResult ? 2 : 1} />
      <section className="overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="preview-lookup-heading">
        <div className="border-b border-border p-4 sm:p-5">
          <h1 id="preview-lookup-heading" className="text-xl font-semibold tracking-tight">Truy vết rò rỉ</h1>
          <p className="mt-1 text-sm text-muted-foreground">
            Hệ thống đọc QR trước. Nếu QR chưa xác định được phiên, hệ thống tự tìm trang và kiểm tra fingerprint V6.
            Ảnh chỉ còn mã CNR thì tra mã ở bên dưới.
          </p>
        </div>
        <div className="p-4 sm:p-5">
          <ImageDropzone staged={lookup.staged} stagedUrl={lookup.stagedUrl} busy={lookingUp}
            onStage={lookup.stageImage} onReject={lookup.setError} onClear={lookup.clearStaged}
            onLookup={file => void lookup.lookup(file)} onPasteClipboard={() => void lookup.pasteFromClipboard()} />
        </div>
        {lookingUp && <p className="px-5 pb-4 text-sm text-muted-foreground" role="status">
          {lookup.checkingV6 ? "Đang kiểm tra phiên V6. Chấm fingerprint có thể mất vài phút." : "Đang tra cứu…"}
        </p>}
        {error && <p className="px-5 pb-4 text-sm text-destructive" role="alert">{error}</p>}
        {complaintId && (
          <p className="mx-4 mb-4 rounded-lg bg-accent px-3 py-2 text-sm text-accent-foreground sm:mx-5">
            Đang truy vết ảnh trong một khiếu nại của độc giả. Bấm tra cứu để bắt đầu, xong có thể{" "}
            <Link to="/admin/complaints" className="font-semibold underline">quay lại khiếu nại</Link> để phản hồi.
          </p>
        )}
        {showWatermarkReader && lookup.staged && <WatermarkReader image={lookup.staged} />}
        <CanaryCodeLookup />
        {leak && <LeakTraceResult result={leak.result} uploadedImage={leak.uploadedImage} />}
        {match && <LegacyTraceResult log={match} />}
        {evidence && <AnalysisResult key={evidence.result.analysisId} analysis={evidence.result}
          uploadedImage={evidence.uploadedImage} lookingUp={lookingUp}
          onLegacyLookup={() => void lookup.lookupLegacy(evidence.uploadedImage)} />}
        {linkedFingerprint && <LinkedFingerprint fingerprint={linkedFingerprint} />}
      </section>

      {linkedTokenId && <TokenSessions tokenId={linkedTokenId} />}
      <InvestigationHistory />
      <RecentSessions />
    </div>
  );
}
