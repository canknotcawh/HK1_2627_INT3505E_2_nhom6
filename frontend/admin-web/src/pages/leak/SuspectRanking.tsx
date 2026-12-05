import { useId } from "react";
import { Link } from "react-router-dom";
import { ListOrdered } from "lucide-react";
import { buttonVariants } from "../../components/ui/button";
import { rankingPath } from "./rankingPath";

/**
 * Bước tiếp theo sau khi truy vết: mở trang riêng xếp hạng người đọc cùng cuốn sách theo Re(w), kèm nhận định AI.
 * Ở đây chỉ có lối vào; kết quả xếp hạng không còn chen vào trang truy vết.
 */
export function SuspectRanking({ bookId, bookTitle, directMatchTokenId, sessionFound = false, pageNumber }: {
  bookId: string;
  bookTitle?: string | null;
  directMatchTokenId?: string | null;
  /** Đã xác định được phiên đọc (dù phiên có gắn canary token hay không). */
  sessionFound?: boolean;
  /** Trang của sách mà ảnh rò khớp được; chuyển sang trang xếp hạng để điền sẵn ô "Trang trong ảnh". */
  pageNumber?: number | null;
}) {
  const headingId = useId();
  return (
    <section aria-labelledby={headingId} className="flex flex-wrap items-center justify-between gap-3 rounded-lg border border-border p-3 sm:p-4">
      <div className="min-w-0 flex-1">
        <h3 id={headingId} className="text-sm font-semibold">
          Xếp hạng nghi vấn{bookTitle ? <> trong sách <span className="font-normal">{bookTitle}</span></> : null}
        </h3>
        <p className="mt-1 text-sm text-muted-foreground">
          {directMatchTokenId
            ? "Mã canary trên ảnh trỏ tới một người đọc: người đó sẽ được đánh dấu “Khớp canary” và đối chiếu với điểm hành vi của mọi người."
            : sessionFound
              ? "Phiên trên ảnh không gắn canary token nên không ghim được người đọc; danh sách xếp người đọc của sách theo điểm Re(w)."
              : "Ảnh chỉ xác định được sách. Xếp hạng người đọc của sách này theo điểm Re(w) để biết nên kiểm tra ai trước."}
        </p>
      </div>
      <Link to={rankingPath({ bookId, bookTitle, tokenId: directMatchTokenId, pageNumber })} className={buttonVariants()}>
        <ListOrdered aria-hidden="true" /> Mở trang xếp hạng
      </Link>
    </section>
  );
}
