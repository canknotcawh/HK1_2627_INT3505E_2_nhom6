import { useId } from "react";
import AiLeakPredictorPanel from "../../components/canary/AiLeakPredictorPanel";

/**
 * Bước tiếp theo sau khi truy vết: xếp hạng người đọc cùng cuốn sách theo Re(w), kèm nhận định AI
 * Có canary token từ ảnh thì người đọc của token đứng đầu với nhãn "Khớp trực tiếp"
 */
export function SuspectRanking({ bookId, bookTitle, directMatchTokenId, sessionFound = false }: {
  bookId: string;
  bookTitle?: string | null;
  directMatchTokenId?: string | null;
  /** Đã xác định được phiên đọc (dù phiên có gắn canary token hay không). */
  sessionFound?: boolean;
}) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="grid gap-3 rounded-lg border border-border p-3 sm:p-4">
      <div>
        <h3 id={headingId} className="text-sm font-semibold">
          Xếp hạng nghi vấn{bookTitle ? <> trong sách <span className="font-normal">{bookTitle}</span></> : null}
        </h3>
        <p className="mt-1 text-sm text-muted-foreground">
          {directMatchTokenId
            ? "Người đọc của phiên trên ảnh được ghim đầu bảng với nhãn “Khớp trực tiếp”; những người đọc khác của sách xếp sau theo điểm Re(w)."
            : sessionFound
              ? "Phiên trên ảnh không gắn canary token nên không ghim được người đọc; bảng xếp người đọc của sách theo điểm Re(w)."
              : "Ảnh chỉ xác định được sách. Xếp hạng người đọc của sách này theo điểm Re(w) để biết nên kiểm tra ai trước."}
          {" "}AI chỉ nhận định bên cạnh, không đổi thứ tự.
        </p>
      </div>
      <AiLeakPredictorPanel key={`${bookId}:${directMatchTokenId ?? ""}`} bookId={bookId} directMatchTokenId={directMatchTokenId} />
    </section>
  );
}
