import { useId } from "react";
import AiLeakPredictorPanel from "../../components/canary/AiLeakPredictorPanel";

/**
 * Bước tiếp theo sau khi truy vết: xếp hạng người đọc cùng cuốn sách theo Re(w), kèm nhận định AI
 * Có canary token từ ảnh thì người đọc của token được cộng bằng chứng "Khớp canary" và liệt kê đầu bảng
 */
export function SuspectRanking({ bookId, bookTitle, directMatchTokenId, sessionFound = false, pageNumber }: {
  bookId: string;
  bookTitle?: string | null;
  directMatchTokenId?: string | null;
  /** Đã xác định được phiên đọc (dù phiên có gắn canary token hay không). */
  sessionFound?: boolean;
  /** Trang của sách mà ảnh rò khớp được; điền sẵn vào ô "Trang trong ảnh". */
  pageNumber?: number | null;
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
            ? "Mã canary trên ảnh là một bằng chứng mạnh: người đọc của phiên đó được đánh dấu “Khớp canary” và liệt kê đầu bảng. Điểm của mọi người vẫn tính theo bằng chứng, nên nếu có người điểm cao hơn thì hai bên được gắn cờ để bạn xem kỹ."
            : sessionFound
              ? "Phiên trên ảnh không gắn canary token nên không ghim được người đọc; bảng xếp người đọc của sách theo điểm Re(w)."
              : "Ảnh chỉ xác định được sách. Xếp hạng người đọc của sách này theo điểm Re(w) để biết nên kiểm tra ai trước."}
          {" "}AI chỉ nhận định bên cạnh, không đổi thứ tự.
        </p>
      </div>
      <AiLeakPredictorPanel key={`${bookId}:${directMatchTokenId ?? ""}:${pageNumber ?? ""}`} bookId={bookId}
        directMatchTokenId={directMatchTokenId} initialPageNumber={pageNumber} />
    </section>
  );
}
