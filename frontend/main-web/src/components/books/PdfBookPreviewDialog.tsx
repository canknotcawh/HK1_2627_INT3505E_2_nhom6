import { useCallback, useEffect, useRef, useState } from "react";
import { isAxiosError } from "axios";
import { LoaderCircle, X } from "lucide-react";
import { fetchPdfPreviewPage } from "../../lib/book-preview";
import type { PdfPreviewSession } from "../../lib/book-preview";
import { Button } from "../ui/button";

type Props = {
  bookId: string;
  title: string;
  session: PdfPreviewSession | "loading" | "error";
  onClose: () => void;
};

const demoTitle = "giáo trình kiểm thử phần mềm";
const demoLayout = { blockSize: 128, footerHeight: 34 };

function PdfPage({ bookId, page, token, onExpired, showGrid, dwtLayout }: {
  bookId: string;
  page: number;
  token: string;
  onExpired: () => void;
  showGrid: boolean;
  dwtLayout: PdfPreviewSession["dwtLayout"];
}) {
  const [image, setImage] = useState<string>();
  const [loaded, setLoaded] = useState<{ url: string; width: number; height: number }>();
  const [error, setError] = useState(false);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    const request = new AbortController();
    let url: string | undefined;
    fetchPdfPreviewPage(bookId, page, token, request.signal)
      .then(blob => {
        if (request.signal.aborted) return;
        url = URL.createObjectURL(blob);
        setImage(url);
      })
      .catch(requestError => {
        if (request.signal.aborted) return;
        if (isAxiosError(requestError) && requestError.response?.status === 410) {
          onExpired();
        } else {
          setError(true);
        }
      });
    return () => {
      request.abort();
      if (url) URL.revokeObjectURL(url);
    };
  }, [attempt, bookId, onExpired, page, token]);

  if (image) {
    const layout = dwtLayout ?? demoLayout;
    const dimensions = loaded?.url === image ? loaded : undefined;
    const contentHeight = dimensions ? dimensions.height - layout.footerHeight : 0;
    return (
      <div className="book-preview-dialog__image-frame">
        <img className="book-preview-dialog__page-image" src={image} alt={`Trang ${page} của bản đọc thử`}
          onLoad={showGrid ? ({ currentTarget }) => setLoaded({
            url: image, width: currentTarget.naturalWidth, height: currentTarget.naturalHeight,
          }) : undefined} />
        {showGrid && dimensions && contentHeight > 0 && (
          <div
            key={image}
            className="book-preview-dialog__dwt-grid"
            style={{
              height: `${100 * contentHeight / dimensions.height}%`,
              backgroundSize: `${100 * layout.blockSize / dimensions.width}% ${100 * layout.blockSize / contentHeight}%`,
            }}
            aria-hidden="true"
          >
            <div className="book-preview-dialog__dwt-full-blocks" style={{
              width: `${100 * (dimensions.width - dimensions.width % layout.blockSize) / dimensions.width}%`,
              height: `${100 * (contentHeight - contentHeight % layout.blockSize) / contentHeight}%`,
            }} />
            <span>{dwtLayout ? "Khối DWT" : "Lưới DWT minh họa"} · {layout.blockSize}×{layout.blockSize} px</span>
          </div>
        )}
      </div>
    );
  }
  if (error) {
    return (
      <div className="book-preview-dialog__message flex-col" role="alert">
        <span>Không tải được trang này.</span>
        <Button size="sm" variant="outline" onClick={() => {
          setError(false);
          setAttempt(value => value + 1);
        }}>Thử lại</Button>
      </div>
    );
  }
  return <div className="book-preview-dialog__message" role="status">Đang tải trang {page}…</div>;
}

export default function PdfBookPreviewDialog({ bookId, title, session, onClose }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const nextPageRef = useRef<HTMLDivElement>(null);
  const [visiblePageCount, setVisiblePageCount] = useState(1);
  const [deadlineReached, setDeadlineReached] = useState(false);
  const [secondsLeft, setSecondsLeft] = useState<number>();
  const expiresAt = typeof session === "object" ? session.expiresAt : undefined;
  const expired = deadlineReached || secondsLeft === 0;
  const hasNextPage = typeof session === "object" && !expired && visiblePageCount < session.pageCount;
  const showGrid = title.normalize("NFC").trim().toLocaleLowerCase("vi") === demoTitle;
  const markExpired = useCallback(() => setDeadlineReached(true), []);

  useEffect(() => {
    const dialog = dialogRef.current;
    dialog?.showModal();
    return () => dialog?.close();
  }, []);

  useEffect(() => {
    if (!expiresAt) return;
    const deadline = Date.parse(expiresAt);
    const tick = () => {
      const seconds = Math.max(0, Math.ceil((deadline - Date.now()) / 1000));
      setSecondsLeft(seconds);
      if (seconds === 0) window.clearInterval(timer);
    };
    const timer = window.setInterval(tick, 250);
    tick();
    return () => window.clearInterval(timer);
  }, [expiresAt]);

  useEffect(() => {
    const nextPage = nextPageRef.current;
    if (!hasNextPage || !nextPage) return;

    const observer = new IntersectionObserver(([entry]) => {
      if (entry?.isIntersecting) {
        observer.disconnect();
        setVisiblePageCount(visiblePageCount + 1);
      }
    }, { root: viewportRef.current, rootMargin: "0px 0px 160px" });
    observer.observe(nextPage);
    return () => observer.disconnect();
  }, [hasNextPage, visiblePageCount]);

  const remaining = expired ? 0 : secondsLeft;
  const clock = remaining === undefined ? undefined
    : `${String(Math.floor(remaining / 60)).padStart(2, "0")}:${String(remaining % 60).padStart(2, "0")}`;

  return (
    <dialog
      ref={dialogRef}
      className="book-preview-dialog"
      aria-labelledby="pdf-book-preview-title"
      onCancel={event => { event.preventDefault(); onClose(); }}
      onClick={event => { if (event.target === event.currentTarget) onClose(); }}
    >
      <header className="book-preview-dialog__header">
        <h2 id="pdf-book-preview-title" className="truncate text-sm font-semibold sm:text-base">Đọc thử · {title}</h2>
        {clock && <span className="book-preview-dialog__timer" role="timer" aria-label={`Thời gian đọc thử còn lại ${clock}`}>{clock}</span>}
        <button type="button" onClick={onClose} aria-label="Đóng preview"
          className="inline-flex size-9 shrink-0 items-center justify-center rounded-full hover:bg-gray-500/15 focus-visible:outline-2">
          <X className="size-5" aria-hidden="true" />
        </button>
      </header>
      <div className="book-preview-dialog__pdf-scroll" ref={viewportRef} tabIndex={0}>
        {session === "loading" && (
          <div className="book-preview-dialog__message" role="status">
            <LoaderCircle className="size-5 animate-spin" aria-hidden="true" /> Đang mở bản đọc thử…
          </div>
        )}
        {session === "error" && (
          <p className="book-preview-dialog__message" role="alert">Không thể mở bản đọc thử. Hãy đóng cửa sổ rồi thử lại.</p>
        )}
        {typeof session === "object" && (expired
          ? <p className="book-preview-dialog__message" role="status">Phiên đọc thử đã hết hạn.</p>
          : Array.from({ length: visiblePageCount }, (_, index) => (
            <div className="book-preview-dialog__pdf-page" key={index + 1}>
              <PdfPage bookId={bookId} page={index + 1} token={session.token} onExpired={markExpired}
                showGrid={showGrid} dwtLayout={session.dwtLayout} />
            </div>
          )))}
        {hasNextPage && <div ref={nextPageRef} className="h-px" aria-hidden="true" />}
      </div>
    </dialog>
  );
}
