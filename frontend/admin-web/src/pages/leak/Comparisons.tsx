import { useEffect, useMemo, useState } from "react";
import type { ReactNode } from "react";
import apiClient from "../../lib/api-client";
import { ComparisonImage, MarkedImage } from "./ComparisonImages";
import { logPath } from "./types";
import type { Analysis, Box, LeakResult } from "./types";

/** Khung hai cột "ảnh nghi vấn / ảnh gốc" dùng chung cho cả hai kiểu kết quả. */
function CompareLayout({ className, toggleLabel, checked, disabled, onToggle, suspect, referenceCaption, reference }: {
  className: string;
  toggleLabel: string;
  checked: boolean;
  disabled: boolean;
  onToggle: (value: boolean) => void;
  suspect: ReactNode;
  referenceCaption: string;
  reference: ReactNode;
}) {
  return (
    <div className={className}>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <h3 className="text-sm font-semibold">Ảnh đối chứng</h3>
        <label className="flex items-center gap-2 text-sm">
          <input type="checkbox" checked={checked} disabled={disabled} onChange={event => onToggle(event.target.checked)} />
          {toggleLabel}
        </label>
      </div>
      <div className="grid items-start gap-4 @min-[32rem]:grid-cols-2">
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">Ảnh nghi vấn</figcaption>
          {suspect}
        </figure>
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">{referenceCaption}</figcaption>
          {reference}
        </figure>
      </div>
    </div>
  );
}

/** Đối chiếu ảnh nghi vấn với trang gốc của phiên đã xác định bằng QR. */
export function PageComparison({ analysis, uploadedImage }: { analysis: Analysis; uploadedImage: Blob }) {
  const log = analysis.session;
  const pageNumber = analysis.coverage?.pageNumber ?? analysis.alignment?.pageNumber ?? log?.pageNumbers?.[0];
  const [original, setOriginal] = useState<{ pageNumber: number; image?: Blob }>();
  const [markersEnabled, setMarkersEnabled] = useState(true);
  const fingerprint = log?.fingerprint;
  const currentOriginal = original?.pageNumber === pageNumber ? original : undefined;
  const { alignment, coverage } = analysis;

  const markers = useMemo(() => analysis.qrRegions.filter(region => region.fingerprint), [analysis.qrRegions]);
  const suspectMarkers = useMemo<Box[]>(() => coverage ? [...markers, coverage.suspect] : markers, [markers, coverage]);
  const referenceMarkers = useMemo<Box[]>(() => coverage ? [coverage.original] : markers.flatMap(marker => {
    if (marker.pageNumber !== pageNumber || marker.fingerprint !== fingerprint) return [];
    if (marker.original) return [{ ...marker, ...marker.original }];
    if (marker.cell || alignment?.pageNumber !== pageNumber) return [];
    return alignment ? [{ ...marker, x: marker.x + alignment.x, y: marker.y + alignment.y }] : [];
  }), [markers, coverage, alignment, pageNumber, fingerprint]);

  const showMarkers = markersEnabled && markers.length > 0;

  useEffect(() => {
    if (pageNumber === undefined || !fingerprint) return;
    const request = new AbortController();
    apiClient.get<Blob>(`${logPath}/${encodeURIComponent(fingerprint)}/pages/${pageNumber}`, {
      responseType: "blob", signal: request.signal,
    }).then(({ data }) => {
      if (!request.signal.aborted) setOriginal({ pageNumber, image: data });
    }).catch(() => {
      if (!request.signal.aborted) setOriginal({ pageNumber });
    });
    return () => request.abort();
  }, [fingerprint, pageNumber]);

  const originalLabel = `Bản gốc trang ${pageNumber}`;
  let reference: ReactNode;
  if (pageNumber === undefined) {
    reference = <p className="text-sm text-muted-foreground">Chưa xác định được trang gốc.</p>;
  } else if (currentOriginal?.image) {
    reference = showMarkers && referenceMarkers.length > 0
      ? <MarkedImage image={currentOriginal.image} label={originalLabel} markers={referenceMarkers} />
      : <>
        <ComparisonImage image={currentOriginal.image} label={originalLabel} />
        {showMarkers && <p className="text-sm text-muted-foreground">Chưa xác định được vị trí mã trên bản gốc.</p>}
      </>;
  } else if (currentOriginal) {
    reference = <p className="text-sm text-destructive" role="alert">Không tải được ảnh gốc của trang này.</p>;
  } else {
    reference = <p className="text-sm text-muted-foreground" role="status">Đang tải ảnh gốc…</p>;
  }

  return (
    <CompareLayout className="grid gap-3 border-t border-border px-4 py-5 sm:px-5"
      toggleLabel="Hiển thị" checked={showMarkers} disabled={!markers.length} onToggle={setMarkersEnabled}
      suspect={showMarkers ? <MarkedImage image={uploadedImage} label="Ảnh nghi vấn" markers={suspectMarkers} />
        : <ComparisonImage image={uploadedImage} label="Ảnh nghi vấn" />}
      referenceCaption="Bản gốc" reference={reference} />
  );
}

/** Đối chiếu ảnh nghi vấn với ảnh tham chiếu của trang mà fingerprint V6 xác định. */
export function LeakPageComparison({ result, uploadedImage }: { result: LeakResult; uploadedImage: Blob }) {
  const [reference, setReference] = useState<Blob | null>();
  const [showBox, setShowBox] = useState(true);
  const { bookId, pdfVersion, pageNumber, coverage } = result;
  const hasReference = !!bookId && !!pdfVersion && pageNumber != null;
  const suspectMarkers = useMemo(() => coverage ? [coverage.suspect] : [], [coverage]);
  const originalMarkers = useMemo(() => coverage ? [coverage.original] : [], [coverage]);
  const boxVisible = showBox && !!coverage;

  useEffect(() => {
    if (!hasReference) return;
    const request = new AbortController();
    apiClient.get<Blob>(`/admin/books/${bookId}/pdf-versions/${encodeURIComponent(pdfVersion)}/pages/${pageNumber}`, {
      responseType: "blob", signal: request.signal,
    }).then(({ data }) => { if (!request.signal.aborted) setReference(data); })
      .catch(() => { if (!request.signal.aborted) setReference(null); });
    return () => request.abort();
  }, [hasReference, bookId, pdfVersion, pageNumber]);

  return (
    <CompareLayout className="grid gap-3 border-t border-border pt-5"
      toggleLabel="Hiển thị vùng đối chiếu" checked={boxVisible} disabled={!coverage} onToggle={setShowBox}
      suspect={boxVisible ? <MarkedImage image={uploadedImage} label="Ảnh nghi vấn" markers={suspectMarkers} orientation="from-image" />
        : <ComparisonImage image={uploadedImage} label="Ảnh nghi vấn" />}
      referenceCaption="Ảnh gốc"
      reference={reference
        ? boxVisible ? <MarkedImage image={reference} label="Ảnh gốc" markers={originalMarkers} />
          : <ComparisonImage image={reference} label="Ảnh gốc" />
        : <p className="text-sm text-muted-foreground" role="status">
          {!hasReference ? "Chưa xác định được ảnh gốc." : reference === null ? "Không tải được ảnh gốc." : "Đang tải ảnh gốc…"}
        </p>} />
  );
}
