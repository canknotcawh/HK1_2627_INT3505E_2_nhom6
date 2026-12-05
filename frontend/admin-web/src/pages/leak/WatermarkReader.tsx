import { useState } from "react";
import { Link } from "react-router-dom";
import { LoaderCircle, ScanText } from "lucide-react";
import { buttonVariants } from "../../components/ui/button";
import { actionErrorMessage } from "../../lib/http-errors";
import { readWatermark, type WatermarkTrace } from "../../lib/leak-predictor";
import { rankingPath } from "./rankingPath";

const MATCH_LABEL = { FULL: "Khớp đủ mã", PARTIAL: "Khớp một đoạn mã", NONE: "Không khớp mã" } as const;
const dateOnly = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });

/**
 * Dùng khi ảnh không có QR hay trang để dò nhưng còn thấy chữ watermark (email, mã CNR) trên ảnh: nhờ AI đọc chữ,
 * rồi liệt kê token khớp. Chỉ chạy khi admin bấm, vì ảnh được gửi tới dịch vụ AI.
 */
export function WatermarkReader({ image }: { image: Blob }) {
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [trace, setTrace] = useState<WatermarkTrace>();

  const run = async () => {
    setBusy(true);
    setError("");
    try {
      setTrace(await readWatermark(image));
    } catch (e) {
      setError(actionErrorMessage(e, "Không đọc được watermark. Kiểm tra dịch vụ AI rồi thử lại."));
    } finally {
      setBusy(false);
    }
  };

  const nothing = trace && !trace.read.emails.length && !trace.read.cnrCodes.length;
  return (
    <section aria-labelledby="watermark-heading" className="mx-4 mb-4 rounded-lg border border-border p-4 sm:mx-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="min-w-0 flex-1">
          <h2 id="watermark-heading" className="text-sm font-semibold">Đọc chữ watermark trên ảnh</h2>
          <p className="mt-1 text-sm text-muted-foreground">
            Ảnh không có QR hoặc không dò được trang? Nhờ AI đọc email và mã CNR in chìm trên ảnh. Ảnh sẽ được gửi tới dịch vụ AI.
          </p>
        </div>
        <button type="button" onClick={() => void run()} disabled={busy} className={buttonVariants({ variant: "outline" })}>
          {busy ? <LoaderCircle className="animate-spin" aria-hidden="true" /> : <ScanText aria-hidden="true" />}
          {busy ? "Đang đọc…" : trace ? "Đọc lại" : "Đọc watermark"}
        </button>
      </div>
      {error && <p role="alert" className="mt-3 text-sm text-destructive">{error}</p>}
      {trace && (
        <div className="mt-4 grid gap-3 text-sm">
          {nothing ? (
            <p className="text-muted-foreground">AI không đọc được chữ watermark nào trên ảnh này (ảnh có thể quá nhỏ hoặc đã bị xóa watermark).</p>
          ) : (
            <p>
              Đọc được: {trace.read.emails.map((e) => <span key={e} className="mr-2 rounded bg-muted px-1.5 py-0.5 font-medium">{e}</span>)}
              {trace.read.cnrCodes.map((c) => <span key={c} className="mr-2 rounded bg-muted px-1.5 py-0.5 font-mono font-medium">CNR-…{c}</span>)}
              {trace.read.datetimes.map((d) => <span key={d} className="mr-2 text-muted-foreground">{d}</span>)}
              <span className="block pt-1 text-xs text-muted-foreground">Chữ bị cắt hoặc đọc sai là chuyện thường gặp: hãy đối chiếu trước khi kết luận.</span>
            </p>
          )}
          {trace.candidates.length > 0 && (
            <ul className="grid gap-2">
              {trace.candidates.map((c) => (
                <li key={c.tokenId} className="flex flex-wrap items-center gap-x-4 gap-y-1 rounded-lg border border-border p-3">
                  <span className="min-w-0 flex-1">
                    <span className="block font-medium">{c.fullName} · {c.email}</span>
                    <span className="block text-muted-foreground">
                      {c.bookTitle} · <span className="font-mono">{c.code}</span>{c.issuedAt && ` · cấp ${dateOnly.format(new Date(c.issuedAt))}`}
                    </span>
                    <span className="mt-1 flex flex-wrap gap-1.5 text-xs font-semibold">
                      {c.emailMatch && <span className="rounded-full bg-accent px-2 py-0.5 text-accent-foreground">Khớp email</span>}
                      <span className={`rounded-full px-2 py-0.5 ${c.codeMatch === "NONE" ? "bg-muted text-muted-foreground" : "bg-accent text-accent-foreground"}`}>{MATCH_LABEL[c.codeMatch]}</span>
                    </span>
                  </span>
                  <Link to={rankingPath({ bookId: c.bookId, bookTitle: c.bookTitle, tokenId: c.tokenId })} className={buttonVariants({ size: "sm" })}>
                    Xếp hạng nghi vấn
                  </Link>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}
    </section>
  );
}
