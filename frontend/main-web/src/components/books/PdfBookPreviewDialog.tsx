import { useCallback, useEffect, useRef, useState } from "react";
import { isAxiosError } from "axios";
import { LoaderCircle, RefreshCw, X } from "lucide-react";
import { fetchPdfPreviewPage, reportPreviewEvent } from "../../lib/book-preview";
import type { PdfPreviewSession, PreviewSuspiciousReason } from "../../lib/book-preview";
import { isScreenshotShortcut } from "../../lib/security-events";
import { Button } from "../ui/button";

type Props = {
  bookId: string;
  title: string;
  session: PdfPreviewSession | "loading" | "error";
  onClose: () => void;
  onRefresh: (signal: AbortSignal) => Promise<void>;
};

function PdfPage({ bookId, page, token, onExpired, onReady }: {
  bookId: string;
  page: number;
  token: string;
  onExpired: () => void;
  onReady?: () => void;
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
    return <img className="book-preview-dialog__page-image" src={image} onLoad={onReady} alt={`Trang ${page} của bản đọc thử`} />;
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
  const [readyToken, setReadyToken] = useState<string>();
  const [expiredToken, setExpiredToken] = useState<string>();
  const [refreshing, setRefreshing] = useState(false);
  const [refreshError, setRefreshError] = useState(false);
  const refreshRequest = useRef<AbortController>(null);
  const scrollPosition = useRef(0);
  const currentToken = typeof session === "object" ? session.token : undefined;
  const [clockReading, setClockReading] = useState<{ expiresAt: string; seconds: number }>();
  const expiresAt = typeof session === "object" ? session.expiresAt : undefined;
  const secondsLeft = clockReading?.expiresAt === expiresAt ? clockReading?.seconds : undefined;
  const expired = (currentToken !== undefined && expiredToken === currentToken) || secondsLeft === 0;
  const hasNextPage = typeof session === "object" && readyToken === session.token && !expired && visiblePageCount < session.pageCount;
  const markExpired = useCallback(() => setExpiredToken(currentToken), [currentToken]);

  function close() {
    if (currentToken) reportPreviewEvent(bookId, currentToken, "CLOSE");
    onClose();
  }

  function flag(reason: PreviewSuspiciousReason) {
    if (currentToken && !expired) reportPreviewEvent(bookId, currentToken, "SUSPICIOUS", reason);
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
    if (!viewport || !currentToken || readyToken !== currentToken || expired) return;
    viewport.scrollTop = scrollPosition.current;
  }, [currentToken, expired, readyToken]);

  const remaining = expired ? 0 : secondsLeft;
  const clock = remaining === undefined ? undefined
    : `${String(Math.floor(remaining / 60)).padStart(2, "0")}:${String(remaining % 60).padStart(2, "0")}`;

  return (
    <dialog
      ref={dialogRef}
      className="book-preview-dialog"
      aria-labelledby="pdf-book-preview-title"
      onCancel={event => { event.preventDefault(); close(); }}
      onClick={event => { if (event.target === event.currentTarget) close(); }}
      onContextMenu={event => {
        event.preventDefault();
        flag("right-click");
      }}
      onKeyDown={event => {
        if (event.key === "PrintScreen" || isScreenshotShortcut(event)) {
          flag("screenshot-key");
          return;
        }
        if (!event.ctrlKey && !event.metaKey) return;
        const key = event.key.toLowerCase();
        if (key === "s" || key === "p" || key === "c" || key === "a") {
          event.preventDefault();
          const reasons = { s: "save-shortcut", p: "print-shortcut", c: "copy-shortcut", a: "select-all-shortcut" } as const;
          flag(reasons[key]);
        }
      }}
      onCopy={event => {
        event.preventDefault();
        flag("copy");
      }}
      onDragStart={event => event.preventDefault()}
    >
      <header className="book-preview-dialog__header">
        <h2 id="pdf-book-preview-title" className="min-w-0 flex-1 truncate text-sm font-semibold sm:text-base">Đọc thử · {title}</h2>
        {clock && <span className="book-preview-dialog__timer" role="timer" aria-label={`Thời gian đọc thử còn lại ${clock}`}>{clock}</span>}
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
      <div className="book-preview-dialog__pdf-scroll" ref={viewportRef} tabIndex={0}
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
          : Array.from({ length: readyToken === session.token ? Math.min(visiblePageCount, session.pageCount) : 1 }, (_, index) => (
            <div className="book-preview-dialog__pdf-page" key={index + 1}>
              <PdfPage key={session.token} bookId={bookId} page={index + 1} token={session.token} onExpired={markExpired}
                onReady={index === 0 ? () => setReadyToken(session.token) : undefined} />
            </div>
          )))}
        {hasNextPage && <div ref={nextPageRef} className="h-px" aria-hidden="true" />}
      </div>
      <footer className="border-t px-4 py-2 text-xs text-muted-foreground">
        Mọi thao tác mở, đóng, tải lại và hành vi tải/sao chép đều được ghi lại.
      </footer>
    </dialog>
  );
}
