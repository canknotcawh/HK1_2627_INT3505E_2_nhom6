import { useEffect, useRef, useState } from "react";
import type { FormEvent } from "react";
import { ChevronLeft, ChevronRight, FileImage, RefreshCw, Search } from "lucide-react";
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

type LogPage = {
  content: PreviewLog[];
  page: { number: number; totalPages: number };
};

const logPath = "/admin/book-preview-logs";
const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "medium" });
const inputClass = "h-10 min-w-0 flex-1 rounded-lg border border-input bg-background px-3 text-sm focus-visible:outline-2 focus-visible:outline-ring";

async function clipboardImageAsPng(file: File): Promise<File> {
  if (file.type === "image/png") return file;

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
    return new File([png], "clipboard.png", { type: "image/png" });
  } finally {
    bitmap.close();
  }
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
              <td className="px-4 py-3">
                {log.userId && log.readerName ? (
                  <Link className="block min-w-32 wrap-anywhere text-primary underline underline-offset-2"
                    to={`/admin/users/${log.userId}`}>{log.readerName}</Link>
                ) : <span className="text-muted-foreground" title={log.userId ?? undefined}>
                  {log.userId ? "Tài khoản không còn tồn tại" : "Khách"}
                </span>}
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

  return <img ref={imageRef} alt={label} className="block max-h-[70vh] w-full object-contain object-top" />;
}

function PageComparison({ log, uploadedImage }: { log: PreviewLog; uploadedImage: File }) {
  const pages = log.pageNumbers ?? [];
  const [pageNumber, setPageNumber] = useState<number | undefined>(pages[0]);
  const [original, setOriginal] = useState<{ pageNumber: number; image?: Blob }>();
  const currentOriginal = original?.pageNumber === pageNumber ? original : undefined;

  useEffect(() => {
    if (pageNumber === undefined) return;
    const request = new AbortController();
    apiClient.get<Blob>(`${logPath}/original-page`, {
      params: { fingerprint: log.fingerprint, pageNumber },
      responseType: "blob", signal: request.signal,
    }).then(({ data }) => {
      if (!request.signal.aborted) setOriginal({ pageNumber, image: data });
    }).catch(() => {
      if (!request.signal.aborted) setOriginal({ pageNumber });
    });
    return () => request.abort();
  }, [log.fingerprint, pageNumber]);

  return (
    <div className="grid gap-4 border-t border-border p-4 sm:p-5">
      {pageNumber === undefined ? (
        <p className="text-sm text-muted-foreground">Ảnh tải lên chưa xác định được số trang.</p>
      ) : (
        <div className="flex flex-wrap items-center gap-3">
          <p className="text-sm font-semibold">Trang ở {pageNumber}</p>
          {pages.length > 1 && (
            <select aria-label="Chọn trang đối chứng" value={pageNumber} className="rounded-md border border-input bg-background px-2 py-1 text-sm"
              onChange={event => { setOriginal(undefined); setPageNumber(Number(event.target.value)); }}>
              {pages.map(number => <option key={number} value={number}>Trang {number}</option>)}
            </select>
          )}
        </div>
      )}
      {pageNumber !== undefined && <h2 className="text-sm font-semibold">Đối chứng</h2>}
      <div className="grid items-start gap-4 sm:grid-cols-2">
        <figure className="grid min-w-0 gap-2">
          <figcaption className="text-sm font-medium">Ảnh tải lên</figcaption>
          <ComparisonImage image={uploadedImage} label="Ảnh tải lên" />
        </figure>
        {pageNumber !== undefined && (
          <figure className="grid min-w-0 gap-2">
            <figcaption className="text-sm font-medium">Ảnh gốc</figcaption>
            {currentOriginal?.image
              ? <ComparisonImage image={currentOriginal.image} label={`Ảnh gốc trang ${pageNumber}`} />
              : currentOriginal
                ? <p className="text-sm text-destructive" role="alert">Không tải được ảnh gốc của trang này.</p>
                : <p className="text-sm text-muted-foreground" role="status">Đang tải ảnh gốc…</p>}
          </figure>
        )}
      </div>
    </div>
  );
}

export default function PreviewLogsPage() {
  const [page, setPage] = useState(0);
  const [reload, setReload] = useState(0);
  const [recent, setRecent] = useState<LogPage>();
  const [loading, setLoading] = useState(true);
  const [listError, setListError] = useState("");
  const [fingerprint, setFingerprint] = useState("");
  const [image, setImage] = useState<File>();
  const [imageError, setImageError] = useState("");
  const fileInputRef = useRef<HTMLInputElement>(null);
  const imageSelection = useRef(0);
  const [lookingUp, setLookingUp] = useState(false);
  const [lookupError, setLookupError] = useState("");
  const [match, setMatch] = useState<{ log: PreviewLog; uploadedImage?: File }>();

  useEffect(() => {
    let active = true;
    function pasteImage(event: ClipboardEvent) {
      const file = Array.from(event.clipboardData?.files ?? []).find(item => item.type.startsWith("image/"));
      if (!file) return;
      event.preventDefault();
      const selection = ++imageSelection.current;
      setImage(undefined);
      setImageError("");
      void clipboardImageAsPng(file).then(png => {
        if (active && imageSelection.current === selection) setImage(png);
      }).catch(() => {
        if (active && imageSelection.current === selection) setImageError("Không đọc được ảnh đã dán.");
      });
    }

    window.addEventListener("paste", pasteImage);
    return () => {
      active = false;
      window.removeEventListener("paste", pasteImage);
    };
  }, []);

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

  async function lookup(event: FormEvent<HTMLFormElement>, kind: "code" | "image") {
    event.preventDefault();
    setMatch(undefined);
    setLookupError("");
    const code = fingerprint.trim();
    if (kind === "code" && !/^[0-9a-f]{12}$/i.test(code)) {
      setLookupError("Mã phiên phải gồm 12 ký tự hex (0–9, a–f).");
      return;
    }
    if (kind === "image" && !image) return;

    setLookingUp(true);
    try {
      const { data } = kind === "code"
        ? await apiClient.get<PreviewLog>(`${logPath}/lookup`, { params: { fingerprint: code } })
        : await apiClient.post<PreviewLog>(`${logPath}/lookup-image`, image, { headers: { "Content-Type": "image/png" } });
      setMatch({ log: data, uploadedImage: kind === "image" ? image : undefined });
    } catch (error) {
      setLookupError(actionErrorMessage(error, "Tra cứu thất bại. Vui lòng thử lại."));
    } finally {
      setLookingUp(false);
    }
  }

  function changePage(next: number) {
    setLoading(true);
    setPage(next);
  }

  return (
    <div className="mx-auto grid max-w-7xl gap-5">
      <section className="overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="preview-lookup-heading">
        <div className="border-b border-border p-4 sm:p-5">
          <h1 id="preview-lookup-heading" className="text-xl font-semibold tracking-tight">Nhật ký đọc thử</h1>
          <p className="mt-1 text-sm text-muted-foreground">Tra cứu bằng mã phiên hoặc ảnh chụp màn hình PNG có chứa dấu nhận diện trên trang.</p>
        </div>
        <div className="grid gap-5 p-4 sm:p-5 xl:grid-cols-2">
          <form className="grid min-w-0 gap-2" onSubmit={event => void lookup(event, "code")}>
            <label htmlFor="preview-fingerprint" className="text-sm font-medium">Mã phiên</label>
            <div className="flex flex-wrap gap-2">
              <input id="preview-fingerprint" className={`${inputClass} font-mono`} value={fingerprint} spellCheck={false}
                autoComplete="off" placeholder="12 ký tự hex" onChange={event => setFingerprint(event.target.value)} />
              <Button type="submit" className="h-10 px-3" disabled={lookingUp || !fingerprint.trim()}>
                <Search aria-hidden="true" /> Tra theo mã
              </Button>
            </div>
          </form>
          <form className="grid min-w-0 gap-2" onSubmit={event => void lookup(event, "image")}>
            <span id="preview-image-label" className="text-sm font-medium">Ảnh PNG</span>
            <div className="flex flex-wrap items-center gap-2">
              <input ref={fileInputRef} aria-labelledby="preview-image-label" type="file" accept=".png,image/png" hidden
                onChange={event => {
                  const selected = event.currentTarget.files?.[0];
                  event.currentTarget.value = "";
                  if (!selected) return;
                  imageSelection.current++;
                  setImage(selected);
                  setImageError("");
                }} />
              <div className="flex min-h-10 min-w-0 flex-1 flex-wrap items-center gap-x-2 gap-y-1 rounded-lg border border-input bg-background px-2 py-1 text-sm">
                <Button type="button" variant="outline" size="sm" onClick={() => fileInputRef.current?.click()}>
                  Choose File
                </Button>
                <span className="whitespace-nowrap text-muted-foreground" title="Ctrl+V">or Paste Image</span>
                <span className="min-w-0 max-w-full truncate" title={image?.name} aria-live="polite">
                  {image?.name ?? "Chưa chọn ảnh"}
                </span>
              </div>
              <Button type="submit" variant="outline" className="h-10 px-3" disabled={lookingUp || !image}>
                <FileImage aria-hidden="true" /> Tra từ ảnh
              </Button>
            </div>
            {imageError && <p className="text-sm text-destructive" role="alert">{imageError}</p>}
          </form>
        </div>
        {lookingUp && <p className="px-5 pb-4 text-sm text-muted-foreground" role="status">Đang tra cứu…</p>}
        {lookupError && <p className="px-5 pb-4 text-sm text-destructive" role="alert">{lookupError}</p>}
        {match && (
          <>
            <LogTable logs={[match.log]} label="Kết quả tra cứu" />
            {match.uploadedImage && <PageComparison log={match.log} uploadedImage={match.uploadedImage} />}
          </>
        )}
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
