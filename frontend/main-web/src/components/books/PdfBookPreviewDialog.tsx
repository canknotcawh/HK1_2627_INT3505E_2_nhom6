import { useCallback, useEffect, useRef, useState } from "react";
import { isAxiosError } from "axios";
import { LoaderCircle, Minus, Plus, RefreshCw, X } from "lucide-react";
import { fetchPdfPreviewPage, reportPreviewEvent } from "../../lib/book-preview";
import type { PdfPreviewSession } from "../../lib/book-preview";
import { Button } from "../ui/button";

type Props = {
  bookId: string;
  title: string;
  session: PdfPreviewSession | "loading" | "error";
  onClose: () => void;
  onRefresh: (signal: AbortSignal) => Promise<void>;
};

function PdfPage({ bookId, page, token, onExpired, onSize }: {
  bookId: string;
  page: number;
  token: string;
  onExpired: () => void;
  onSize: (ratio: number) => void;
}) {
  const [image, setImage] = useState<string>();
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
    return <img className="book-preview-dialog__page-image" src={image} onLoad={event => {
      const { naturalWidth, naturalHeight } = event.currentTarget;
      if (naturalHeight) onSize(naturalWidth / naturalHeight);
    }} alt={`Trang ${page} của bản đọc thử`} />;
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

export default function PdfBookPreviewDialog({ bookId, title, session, onClose, onRefresh }: Props) {
  const dialogRef = useRef<HTMLDialogElement>(null);
  const viewportRef = useRef<HTMLDivElement>(null);
  const nextPageRef = useRef<HTMLDivElement>(null);
  const [visiblePageCount, setVisiblePageCount] = useState(1);
  const [expiredToken, setExpiredToken] = useState<string>();
  const [refreshing, setRefreshing] = useState(false);
  const [refreshError, setRefreshError] = useState(false);
  const refreshRequest = useRef<AbortController>(null);
  const scrollPosition = useRef(0);
  const [pageRatios, setPageRatios] = useState<Record<number, number>>({});
  const [zoom, setZoom] = useState(100);
  const currentToken = typeof session === "object" ? session.token : undefined;
  const [clockReading, setClockReading] = useState<{ expiresAt: string; seconds: number }>();
  const expiresAt = typeof session === "object" ? session.expiresAt : undefined;
  const secondsLeft = clockReading?.expiresAt === expiresAt ? clockReading?.seconds : undefined;
  const expired = (currentToken !== undefined && expiredToken === currentToken) || secondsLeft === 0;
  const hasNextPage = typeof session === "object" && !expired && visiblePageCount < session.pageCount;
  const markExpired = useCallback(() => setExpiredToken(currentToken), [currentToken]);

  function close() {
    if (currentToken) reportPreviewEvent(bookId, currentToken, "CLOSE");
    onClose();
  }

  async function refresh() {
    if (refreshRequest.current) return;
    const request = new AbortController();
    refreshRequest.current = request;
    setRefreshing(true);
    setRefreshError(false);
    try {
      await onRefresh(request.signal);
      if (!request.signal.aborted && currentToken) reportPreviewEvent(bookId, currentToken, "RELOAD");
    } catch {
      if (!request.signal.aborted) setRefreshError(true);
    } finally {
      refreshRequest.current = null;
      if (!request.signal.aborted) setRefreshing(false);
    }
  }

  useEffect(() => () => refreshRequest.current?.abort(), []);

  useEffect(() => {
    if (!currentToken) return;
    const reportClose = (event: PageTransitionEvent) => {
      if (!event.persisted) reportPreviewEvent(bookId, currentToken, "CLOSE");
    };
    window.addEventListener("pagehide", reportClose);
    return () => window.removeEventListener("pagehide", reportClose);
  }, [bookId, currentToken]);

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
      setClockReading({ expiresAt, seconds });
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

  useEffect(() => {
    const viewport = viewportRef.current;
    if (!viewport || !currentToken || expired) return;
    viewport.scrollTop = scrollPosition.current;
  }, [currentToken, expired]);

  const remaining = expired ? 0 : secondsLeft;
  const clock = remaining === undefined ? undefined
    : `${String(Math.floor(remaining / 60)).padStart(2, "0")}:${String(remaining % 60).padStart(2, "0")}`;

  return (
    <dialog
      ref={dialogRef}
      className="book-preview-dialog book-preview-dialog--pdf open:flex open:flex-col"
      aria-labelledby="pdf-book-preview-title"
      onCancel={event => { event.preventDefault(); close(); }}
      onClick={event => { if (event.target === event.currentTarget) close(); }}
    >
      <header className="book-preview-dialog__header flex-wrap">
        <h2 id="pdf-book-preview-title" className="min-w-0 flex-1 truncate text-sm font-semibold sm:text-base">Đọc thử · {title}</h2>
        {clock && <span className="book-preview-dialog__timer" role="timer" aria-label={`Thời gian đọc thử còn lại ${clock}`}>{clock}</span>}
        <div role="group" aria-label="Thu phóng PDF" className="flex shrink-0 items-center rounded-md border">
          <Button type="button" size="icon-sm" variant="ghost" aria-label="Thu nhỏ"
            disabled={zoom <= 50} onClick={() => setZoom(value => Math.max(50, value - 15))}>
            <Minus aria-hidden="true" />
          </Button>
          <span className="min-w-10 text-center text-xs tabular-nums">{zoom}%</span>
          <Button type="button" size="icon-sm" variant="ghost" aria-label="Phóng to"
            disabled={zoom >= 250} onClick={() => setZoom(value => Math.min(250, value + 15))}>
            <Plus aria-hidden="true" />
          </Button>
        </div>
        <Button type="button" size="icon-sm" variant="outline" className="shrink-0 rounded-full"
          aria-label={refreshing ? "Đang cấp phát phiên mới" : "Cấp phát mới"} title="Cấp phát mới"
          disabled={refreshing || session === "loading"} onClick={() => void refresh()}>
          <RefreshCw className={refreshing ? "motion-safe:animate-spin" : undefined} aria-hidden="true" />
        </Button>
        <button type="button" onClick={close} aria-label="Đóng preview"
          className="inline-flex size-9 shrink-0 items-center justify-center rounded-full hover:bg-gray-500/15 focus-visible:outline-2">
          <X className="size-5" aria-hidden="true" />
        </button>
      </header>
      {refreshError && <p className="px-4 py-2 text-sm text-destructive" role="alert">Không thể làm mới phiên đọc. Hãy thử lại.</p>}
      <div className="book-preview-dialog__pdf-scroll min-h-0 shrink" ref={viewportRef} tabIndex={0}
        onScroll={event => { if (!expired) scrollPosition.current = event.currentTarget.scrollTop; }}>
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
          : Array.from({ length: Math.min(visiblePageCount, session.pageCount) }, (_, index) => (
            <div className="book-preview-dialog__pdf-page book-preview-dialog__image-frame overflow-hidden" key={index + 1}
              style={{ width: `${zoom}%`, aspectRatio: pageRatios[index + 1] }}>
              <PdfPage key={session.token} bookId={bookId} page={index + 1} token={session.token} onExpired={markExpired}
                onSize={ratio => setPageRatios(current => current[index + 1] === ratio ? current : { ...current, [index + 1]: ratio })} />
              <div aria-hidden="true" className="pointer-events-none absolute inset-0 select-none overflow-hidden opacity-[0.12]">
                {Array.from({ length: 40 }, (_, mark) => (
                  <span key={mark} className="absolute -rotate-24 whitespace-nowrap text-[13px] font-semibold text-slate-900"
                    style={{ left: `${(mark % 5) * 22 - 5}%`, top: `${Math.floor(mark / 5) * 13}%` }}>
                    {session.watermarkText ?? session.fingerprint}
                  </span>
                ))}
              </div>
            </div>
          )))}
        {hasNextPage && <div ref={nextPageRef} className="h-px" aria-hidden="true" />}
      </div>
      <footer className="border-t px-4 py-2 text-xs text-muted-foreground">
        Thao tác mở, đóng và tải lại trong trình xem được ghi nhận khi có kết nối.
      </footer>
    </dialog>
  );
}
