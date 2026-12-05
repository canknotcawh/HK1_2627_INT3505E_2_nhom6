import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { ArrowLeft, RotateCw } from "lucide-react";
import AiLeakPredictorPanel from "../components/canary/AiLeakPredictorPanel";
import { LeakFlowSteps } from "../components/canary/LeakFlowSteps";
import { LeakRankingResult } from "../components/canary/LeakRankingResult";
import { buttonVariants } from "../components/ui/button";
import { listErrorMessage } from "../lib/http-errors";
import { getLeakInvestigation, type LeakInvestigation } from "../lib/leak-predictor";
import { rankingPath } from "./leak/rankingPath";
import { dateTime } from "./leak/types";

function BackLink() {
  return (
    <Link to="/admin/logs" className="inline-flex items-center gap-1 text-sm text-muted-foreground hover:text-foreground">
      <ArrowLeft className="size-4" aria-hidden="true" /> Quay lại truy vết
    </Link>
  );
}

/** Kết quả đã lưu của một lần điều tra: đọc lại từ lịch sử, không gọi Gemini lần nữa. */
function SavedInvestigation({ id }: { id: string }) {
  const [investigation, setInvestigation] = useState<LeakInvestigation>();
  const [error, setError] = useState("");

  useEffect(() => {
    const request = new AbortController();
    getLeakInvestigation(id, request.signal)
      .then((data) => { if (!request.signal.aborted) setInvestigation(data); })
      .catch((requestError) => { if (!request.signal.aborted) setError(listErrorMessage(requestError)); });
    return () => request.abort();
  }, [id]);

  if (error) return <p className="text-sm text-destructive" role="alert">{error}</p>;
  if (!investigation?.result) return <p className="text-sm text-muted-foreground" role="status">Đang tải kết quả đã lưu…</p>;

  const rerun = investigation.bookId
    ? rankingPath({ bookId: investigation.bookId, bookTitle: investigation.bookTitle, tokenId: investigation.directMatchTokenId })
    : null;
  return (
    <>
      <section className="grid gap-3 rounded-xl border border-border bg-card p-4 text-sm sm:grid-cols-2 lg:grid-cols-4">
        <div><p className="text-xs text-muted-foreground">Sách</p><p className="font-medium">{investigation.bookTitle ?? "Mọi sách"}</p></div>
        <div><p className="text-xs text-muted-foreground">Chạy lúc</p><p className="font-medium tabular-nums">{dateTime.format(new Date(investigation.createdAt))}</p></div>
        <div><p className="text-xs text-muted-foreground">Người chạy</p><p className="font-medium">{investigation.adminEmail ?? "—"}</p></div>
        <div>
          <p className="text-xs text-muted-foreground">Mã canary trên ảnh</p>
          <p className="font-medium">{investigation.directMatchTokenId ? "Có (đã khớp một người đọc)" : "Không có"}</p>
        </div>
      </section>
      <p className="text-sm text-muted-foreground">Đây là kết quả đã lưu, xem lại không tốn lượt gọi AI.</p>
      <LeakRankingResult result={investigation.result} />
      {rerun && (
        <Link to={rerun} className={`${buttonVariants({ variant: "outline" })} w-fit`}>
          <RotateCw aria-hidden="true" /> Chạy lại với dữ liệu mới
        </Link>
      )}
    </>
  );
}

/**
 * Xếp hạng nghi vấn: trang riêng, tách khỏi trang truy vết. Mở từ kết quả truy vết (có bookId, canary, trang) để chạy
 * một lần mới, hoặc từ lịch sử (investigation) để xem lại kết quả đã lưu.
 */
export default function LeakRankingPage() {
  const [query] = useSearchParams();
  const investigationId = query.get("investigation");
  const bookId = query.get("bookId");
  const bookTitle = query.get("bookTitle");
  const tokenId = query.get("tokenId");
  const pageParam = Number(query.get("page"));
  const pageNumber = Number.isInteger(pageParam) && pageParam >= 1 ? pageParam : null;
  const [ranked, setRanked] = useState(false);

  return (
    <div className="mx-auto grid max-w-6xl gap-5">
      <div className="grid gap-2">
        <BackLink />
        <h1 className="text-xl font-semibold tracking-tight">Xếp hạng nghi vấn</h1>
      </div>
      <LeakFlowSteps current={investigationId || ranked ? 4 : 3} />

      {investigationId ? <SavedInvestigation id={investigationId} /> : bookId ? (
        <>
          <section className="rounded-xl border border-border bg-card p-4 text-sm">
            <p>
              Sách: <span className="font-medium">{bookTitle ?? bookId}</span>
              {tokenId && <span className="ml-2 rounded bg-red-50 px-1.5 py-0.5 text-xs font-semibold text-red-700">Có mã canary trên ảnh</span>}
            </p>
            <p className="mt-1 text-muted-foreground">
              {tokenId
                ? "Mã canary trên ảnh là một bằng chứng mạnh: người đọc của phiên đó được đánh dấu “Khớp canary” và liệt kê đầu danh sách. Điểm của mọi người vẫn tính theo bằng chứng, nên nếu có người điểm cao hơn thì hai bên được gắn cờ để bạn xem kỹ."
                : "Ảnh không gắn với canary token nào nên không ghim được người đọc; danh sách xếp người đọc của sách theo điểm Re(w)."}
              {" "}AI chỉ nhận định bên cạnh, không đổi thứ tự.
            </p>
          </section>
          <AiLeakPredictorPanel key={`${bookId}:${tokenId ?? ""}:${pageNumber ?? ""}`} bookId={bookId}
            directMatchTokenId={tokenId} initialPageNumber={pageNumber} onResult={setRanked} />
        </>
      ) : (
        <p className="rounded-xl border border-border bg-card p-5 text-sm text-muted-foreground">
          Chưa chọn sách nào để xếp hạng. Hãy truy vết một ảnh rò hoặc tra mã CNR ở trang truy vết, rồi bấm “Xếp hạng nghi vấn”.
        </p>
      )}
    </div>
  );
}
