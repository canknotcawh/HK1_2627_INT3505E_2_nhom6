import { isAxiosError } from "axios";
import { useEffect, useRef, useState } from "react";
import { EyeOff, LoaderCircle, ShieldAlert, X } from "lucide-react";
import { useAuth } from "../../contexts/AuthContext";
import { loadGoogleBooksApi, previewCandidates, tryLoadViewer } from "../../lib/google-books-preview";
import {
  requestExternalPreviewLink,
  sendReadingCloseBeacon,
  sendReadingEvent,
  type ExternalPreviewLink,
} from "../../lib/reading";
import { reportSecurityEvent } from "../../lib/security-events";

/** Giờ đọc thử do server cấp theo từng người và sách; client chỉ đếm ngược tới hạn server trả về. */
type PreviewQuota = "pending" | "ok" | "exhausted" | "error";

function secondsUntil(isoTime: string): number {
  return Math.max(0, Math.ceil((Date.parse(isoTime) - Date.now()) / 1000));
}

const QR_MODULE_PX = 3;
const QR_QUIET_MODULES = 5;

/** Ma trận QR thành một path SVG; mỗi ô tối là một hình vuông cạnh QR_MODULE_PX. */
function qrPath(rows: string[]): string {
  const parts: string[] = [];
  rows.forEach((row, y) => {
    for (let x = 0; x < row.length; x++) {
      if (row[x] === "1") parts.push(`M${x * QR_MODULE_PX} ${y * QR_MODULE_PX}h${QR_MODULE_PX}v${QR_MODULE_PX}h-${QR_MODULE_PX}z`);
    }
  });
  return parts.join("");
}

type BookPreviewDialogProps = {
  bookId?: string;
  title: string;
  ggId: string | null;
  isbn13?: string | null;
  onClose: () => void;
};

type PreviewState = "loading" | "ready" | "unavailable" | "error";

export default function BookPreviewDialog({ bookId, title, ggId, isbn13, onClose }: BookPreviewDialogProps) {
  const { user } = useAuth();
  const dialogRef = useRef<HTMLDialogElement>(null);
  const viewerRef = useRef<HTMLDivElement>(null);
  const canvasRef = useRef<HTMLDivElement>(null);
  const watermarkRef = useRef<HTMLDivElement>(null);
  // Ghi nhớ đã báo can thiệp: effect dưới phụ thuộc `state` nên sẽ chạy lại khi viewer
  // chuyển loading → ready, và nếu chỉ dùng biến cục bộ thì sự kiện bị ghi trùng.
  const tamperReportedRef = useRef(false);

  const [state, setState] = useState<PreviewState>(ggId || isbn13 ? "loading" : "unavailable");
  const [quota, setQuota] = useState<PreviewQuota>("pending");
  const [secondsLeft, setSecondsLeft] = useState(0);
  const [isObscured, setIsObscured] = useState(false);
  const [obscureReason, setObscureReason] = useState("Tài liệu tạm ẩn vì cửa sổ mất tiêu điểm.");
  const [isTampered, setIsTampered] = useState(false);
  const [canary, setCanary] = useState<ExternalPreviewLink | null>(null);

  // Người đăng nhập đọc thử qua Google Books cũng có canary token: mã hiện trên lớp phủ nhìn thấy được,
  // còn mở/đóng/hành vi đáng ngờ vào cùng dòng thời gian với bản đọc PDF.
  const userId = user?.id;
  useEffect(() => {
    if (!bookId || !userId) {
      setQuota("error");
      return;
    }
    let active = true;
    let link: ExternalPreviewLink | null = null;
    const onPageHide = () => {
      if (link) sendReadingCloseBeacon(link.url);
    };
    requestExternalPreviewLink(bookId)
      .then((issued) => {
        if (!active) {
          // Hộp thoại đã đóng (hoặc effect chạy đôi) trước khi server trả lời: báo đóng để token này không bị tính là còn mở.
          sendReadingCloseBeacon(issued.url);
          return;
        }
        link = issued;
        setCanary(issued);
        setSecondsLeft(secondsUntil(issued.expiresAt));
        setQuota("ok");
        sendReadingEvent(issued.url, "OPEN", "Google Books preview");
        window.addEventListener("pagehide", onPageHide);
      })
      .catch((error) => {
        if (!active) return;
        // Hết giờ đọc thử (hoặc lỗi bất kỳ) thì không tải khung Google: đóng cửa theo mặc định.
        const code = isAxiosError<{ code?: string }>(error) ? error.response?.data?.code : undefined;
        if (code === "PREVIEW_QUOTA_EXHAUSTED") {
          setQuota("exhausted");
        } else {
          setQuota("error");
          setState("error");
        }
      });
    return () => {
      active = false;
      window.removeEventListener("pagehide", onPageHide);
      if (link) sendReadingEvent(link.url, "CLOSE");
    };
  }, [bookId, userId]);

  const expired = quota === "exhausted" || (quota === "ok" && secondsLeft === 0);
  const expiredRef = useRef(false);
  expiredRef.current = expired;

  // Hết giờ: gỡ hẳn khung Google khỏi trang chứ không chỉ làm mờ (làm mờ bằng CSS có thể bị tắt qua DevTools).
  useEffect(() => {
    if (expired) viewerRef.current?.replaceChildren();
  }, [expired]);

  // Blur/obscure screen when window loses focus or tab is hidden
  useEffect(() => {
    let blurTimeout: number | undefined;
    const handleBlur = () => {
      if (blurTimeout !== undefined) window.clearTimeout(blurTimeout);
      blurTimeout = window.setTimeout(() => {
        const activeEl = document.activeElement;
        if (
          activeEl &&
          (activeEl.tagName === "IFRAME" || activeEl.closest(".book-preview-dialog__viewport"))
        ) {
          return;
        }
        setIsObscured(true);
        setObscureReason("Tài liệu tạm ẩn vì mất focus.");
        reportSecurityEvent({
          eventType: "PREVIEW_FOCUS_LOST",
          severity: "LOW",
          bookId,
          bookTitle: title,
          details: "Window blur outside preview iframe",
        });
      }, 80);
    };

    const handleFocus = () => {
      if (blurTimeout !== undefined) window.clearTimeout(blurTimeout);
      setIsObscured(false);
    };

    const handleVisibilityChange = () => {
      if (document.visibilityState === "hidden") {
        setIsObscured(true);
        setObscureReason("Tài liệu tạm ẩn vì mất focus.");
        reportSecurityEvent({
          eventType: "PREVIEW_FOCUS_LOST",
          severity: "LOW",
          bookId,
          bookTitle: title,
          details: "Document visibility changed to hidden during preview",
        });
      } else if (document.visibilityState === "visible" && document.hasFocus()) {
        setIsObscured(false);
      }
    };

    window.addEventListener("blur", handleBlur);
    window.addEventListener("focus", handleFocus);
    document.addEventListener("visibilitychange", handleVisibilityChange);

    return () => {
      if (blurTimeout !== undefined) window.clearTimeout(blurTimeout);
      window.removeEventListener("blur", handleBlur);
      window.removeEventListener("focus", handleFocus);
      document.removeEventListener("visibilitychange", handleVisibilityChange);
    };
  }, [bookId, title]);

  // MutationObserver to protect the watermark overlay from being hidden or deleted
  useEffect(() => {
    const canvasEl = canvasRef.current;
    const watermarkEl = watermarkRef.current;
    if (!canvasEl || !watermarkEl) return;

    let unmounted = false;
    let reportedTamper = tamperReportedRef.current;

    const triggerTamper = (details: string) => {
      setIsTampered(true);
      if (!reportedTamper) {
        reportedTamper = true;
        tamperReportedRef.current = true;
        reportSecurityEvent({
          eventType: "WATERMARK_TAMPERED",
          severity: "CRITICAL",
          bookId,
          bookTitle: title,
          details,
        });
      }
    };

    const verifyWatermark = () => {
      if (unmounted) return true;
      if (!canvasEl.contains(watermarkEl)) {
        triggerTamper("Watermark node removed from canvas");
        return false;
      }
      const style = window.getComputedStyle(watermarkEl);
      if (
        style.display === "none" ||
        style.visibility === "hidden" ||
        parseFloat(style.opacity || "1") < 0.05
      ) {
        triggerTamper(`Watermark style tampered (display=${style.display}, visibility=${style.visibility}, opacity=${style.opacity})`);
        return false;
      }
      return true;
    };

    const canvasObserver = new MutationObserver((mutations) => {
      if (unmounted) return;
      for (const m of mutations) {
        if (m.type === "childList") {
          for (const node of Array.from(m.removedNodes)) {
            if (node === watermarkEl) {
              triggerTamper("Watermark node removed via DOM mutation");
              return;
            }
          }
        }
      }
      verifyWatermark();
    });

    const watermarkObserver = new MutationObserver(() => {
      if (unmounted) return;
      verifyWatermark();
    });

    canvasObserver.observe(canvasEl, { childList: true });
    watermarkObserver.observe(watermarkEl, {
      attributes: true,
      attributeFilter: ["style", "class", "hidden", "aria-hidden"],
    });

    const intervalId = window.setInterval(verifyWatermark, 1000);

    return () => {
      unmounted = true;
      canvasObserver.disconnect();
      watermarkObserver.disconnect();
      window.clearInterval(intervalId);
    };
  }, [bookId, state, title]);

  useEffect(() => {
    const dialog = dialogRef.current;
    if (dialog && !dialog.open) dialog.showModal();
    return () => {
      if (dialog?.open) dialog.close();
    };
  }, []);

  useEffect(() => {
    if ((!ggId && !isbn13) || !viewerRef.current || quota !== "ok") return;

    let active = true;
    let timedOut = false;
    const timeoutId = window.setTimeout(() => {
      timedOut = true;
      if (active) setState("error");
    }, 20000);
    const clearLoadTimeout = () => {
      window.clearTimeout(timeoutId);
    };

    loadGoogleBooksApi()
      .then(async (books) => {
        if (!active || timedOut || !viewerRef.current || expiredRef.current) return;

        const available = await tryLoadViewer(books, viewerRef.current, previewCandidates(ggId, isbn13));
        clearLoadTimeout();
        if (active && !timedOut) setState(available ? "ready" : "unavailable");
      })
      .catch(() => {
        clearLoadTimeout();
        if (active) setState("error");
      });

    return () => {
      active = false;
      clearLoadTimeout();
    };
  }, [ggId, isbn13, quota]);

  useEffect(() => {
    if (!canary) return;
    const tick = () => {
      const remaining = secondsUntil(canary.expiresAt);
      setSecondsLeft(remaining);
      if (remaining === 0) window.clearInterval(intervalId);
    };
    const intervalId = window.setInterval(tick, 250);
    tick();
    return () => window.clearInterval(intervalId);
  }, [canary]);

  const clock = `${String(Math.floor(secondsLeft / 60)).padStart(2, "0")}:${String(secondsLeft % 60).padStart(2, "0")}`;
  const userIdentifier = user?.email || (user?.fullName ? `${user.fullName} (${user.id.slice(0, 8)})` : "Khách (Guest)");
  const timestampStr = new Date().toLocaleDateString("vi-VN", {
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  });

  return (
    <dialog
      ref={dialogRef}
      className="book-preview-dialog"
      aria-labelledby="book-preview-title"
      onCancel={(event) => {
        event.preventDefault();
        onClose();
      }}
      onClick={(event) => {
        if (event.target === event.currentTarget) onClose();
      }}
    >
      <header className="book-preview-dialog__header">
        <h2 id="book-preview-title" className="truncate text-sm font-semibold text-gray-800 sm:text-base">
          Preview: {title}
        </h2>
        {state === "ready" && <span className="book-preview-dialog__label">BẢN ĐỌC THỬ</span>}
        {state === "ready" && (
          <span className="book-preview-dialog__timer" role="timer" aria-label={`Thời gian xem trước còn lại ${clock}`}>
            {clock}
          </span>
        )}
        <button
          type="button"
          onClick={onClose}
          aria-label="Đóng preview"
          className="ml-3 inline-flex size-9 shrink-0 items-center justify-center rounded-full text-gray-500 transition-colors hover:bg-gray-100 hover:text-gray-900 focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-[#e60023]"
        >
          <X className="size-5" aria-hidden="true" />
        </button>
      </header>

      <div
        ref={canvasRef}
        className={`book-preview-dialog__canvas${expired ? " book-preview-dialog__canvas--expired" : ""}`}
      >
        <div className="book-preview-dialog__viewport" ref={viewerRef} />

        {/* Dynamic Watermark Overlay.
            Luôn mount kể cả khi đã phát hiện can thiệp: nếu ai đó gỡ node này khỏi DOM,
            việc React unmount nó sau đó sẽ ném removeChild và làm sập cả app.
            Overlay cảnh báo (z-40) nằm trên watermark (z-10) nên vẫn che nội dung. */}
        {(
          <div
            ref={watermarkRef}
            id="preview-watermark-overlay"
            className="book-preview-dialog__watermark"
            aria-hidden="true"
          >
            <svg className="h-full w-full" xmlns="http://www.w3.org/2000/svg">
              <defs>
                <pattern
                  id="preview-watermark-pattern"
                  width="260"
                  height="150"
                  patternUnits="userSpaceOnUse"
                  patternTransform="rotate(-25)"
                >
                  <text
                    x="15"
                    y="45"
                    fill="currentColor"
                    fillOpacity="0.15"
                    fontSize="12"
                    fontWeight="600"
                    className="fill-gray-900 dark:fill-gray-100"
                  >
                    {userIdentifier}
                  </text>
                  <text
                    x="15"
                    y="70"
                    fill="currentColor"
                    fillOpacity="0.15"
                    fontSize="10"
                    fontWeight="500"
                    className="fill-gray-700 dark:fill-gray-300"
                  >
                    {timestampStr} • UET LMS
                  </text>
                  {canary && (
                    <text
                      x="15"
                      y="100"
                      fill="currentColor"
                      fillOpacity="0.32"
                      fontSize="18"
                      fontWeight="700"
                      letterSpacing="2"
                      className="fill-gray-900 dark:fill-gray-100"
                    >
                      CNR-{canary.tokenSuffix}
                    </text>
                  )}
                </pattern>
                {canary && (() => {
                  const size = canary.qrRows.length * QR_MODULE_PX;
                  const tile = size + QR_QUIET_MODULES * 2 * QR_MODULE_PX;
                  return (
                    <pattern id="preview-qr-pattern" width={tile} height={tile} patternUnits="userSpaceOnUse">
                      <g transform={`translate(${QR_QUIET_MODULES * QR_MODULE_PX} ${QR_QUIET_MODULES * QR_MODULE_PX})`}>
                        <path d={qrPath(canary.qrRows)} fill="#00ffff" fillOpacity="0.03" shapeRendering="crispEdges" />
                      </g>
                    </pattern>
                  );
                })()}
              </defs>
              <rect width="100%" height="100%" fill="url(#preview-watermark-pattern)" />
              {canary && <rect width="100%" height="100%" fill="url(#preview-qr-pattern)" />}
            </svg>
          </div>
        )}

        {/* Focus Loss Obscured Overlay */}
        {!isTampered && isObscured && (
          <div
            className="book-preview-dialog__obscured"
            role="status"
            onClick={() => {
              if (document.hasFocus()) {
                setIsObscured(false);
              }
            }}
          >
            <EyeOff className="size-10 mb-3 text-amber-400" aria-hidden="true" />
            <p className="text-sm sm:text-base font-semibold">{obscureReason}</p>
            <p className="mt-2 text-xs text-gray-300">
              Nhấp chuột vào đây để tiếp tục đọc
            </p>
          </div>
        )}

        {/* Tamper Warning Overlay */}
        {isTampered && (
          <div className="book-preview-dialog__tampered" role="alert">
            <ShieldAlert className="size-12 text-red-500 mb-3" aria-hidden="true" />
            <p className="text-base font-bold text-red-500">CẢNH BÁO AN TOÀN NỘI DUNG</p>
            <p className="mt-2 text-sm text-gray-200 max-w-sm">
              Phát hiện can thiệp vào các thành phần bảo vệ bản quyền. Bản xem trước đã bị tạm khóa.
            </p>
            <button
              type="button"
              onClick={onClose}
              className="mt-4 rounded-lg bg-red-600 px-4 py-2 text-sm font-semibold text-white hover:bg-red-700 transition-colors"
            >
              Đóng xem trước
            </button>
          </div>
        )}

        {expired && (
          <div className="book-preview-dialog__expired" role="status">
            <span>Mượn sách để xem tiếp nội dung</span>
          </div>
        )}
        {state === "loading" && quota !== "exhausted" && (
          <div className="book-preview-dialog__message book-preview-dialog__message--overlay" role="status">
            <LoaderCircle className="size-6 animate-spin" aria-hidden="true" />
            <span>Đang tải bản xem trước…</span>
          </div>
        )}
        {state === "unavailable" && (
          <p className="book-preview-dialog__message book-preview-dialog__message--overlay" role="status">Không có bản xem trước</p>
        )}
        {state === "error" && (
          <p className="book-preview-dialog__message book-preview-dialog__message--overlay" role="alert">
            Không thể tải bản xem trước. Vui lòng thử lại.
          </p>
        )}
      </div>
    </dialog>
  );
}
