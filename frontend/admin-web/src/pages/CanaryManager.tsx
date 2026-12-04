import { useCallback, useState } from "react";
import { useSearchParams } from "react-router-dom";
import { Sparkles } from "lucide-react";
import apiClient from "../lib/api-client";
import { actionErrorMessage } from "../lib/http-errors";
import AiLeakPredictorPanel from "../components/canary/AiLeakPredictorPanel";
import { GroupsTab } from "./canary/GroupsTab";
import { LookupTab } from "./canary/LookupTab";
import { useTokenActivity } from "./canary/useTokenActivity";
import type { TokenSummary } from "./canary/shared";

type Tab = "groups" | "lookup" | "ai";

const tabClass = (active: boolean) =>
  `rounded-lg px-3 py-1.5 text-sm font-medium ${active ? "bg-[#e60023] text-white" : "border border-gray-200 text-gray-700"}`;

/** Theo dõi bản đọc: ai được cấp token, đọc khi nào, từ đâu và có hành vi đáng ngờ nào không. */
export default function CanaryManager() {
  const [searchParams] = useSearchParams();
  const bookId = searchParams.get("bookId") ?? "";
  const linkedTokenId = searchParams.get("tokenId");
  const linkedQuery = searchParams.get("q") ?? "";

  const [tab, setTab] = useState<Tab>(linkedTokenId ? "lookup" : "groups");
  // Liên kết `?q=` mở từ bảng điều tra (kể cả khi đang ở tab AI): chuyển sang danh sách đã lọc sẵn
  const [seenQuery, setSeenQuery] = useState(linkedQuery);
  if (linkedQuery !== seenQuery) {
    setSeenQuery(linkedQuery);
    if (linkedQuery) setTab("groups");
  }
  const [notice, setNotice] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busyId, setBusyId] = useState<string | null>(null);
  const activity = useTokenActivity();
  const { forget } = activity;

  /** Thu hồi một token sau khi hỏi lý do; trả về true khi đã thu hồi để nơi gọi tải lại dữ liệu. */
  const revoke = useCallback(async (token: TokenSummary) => {
    const reason = window.prompt(
      `Thu hồi token ${token.tokenPrefix} của ${token.user.email}. Lý do (ADMIN/RETURNED/LOST/SUSPENDED/PASSWORD_CHANGED):`,
      "ADMIN",
    );
    if (!reason) return false;
    setBusyId(token.id);
    setError(null);
    setNotice(null);
    try {
      await apiClient.post(`/admin/canary-tokens/${token.id}/revoke`, { reason: reason.trim().toUpperCase() });
      setNotice(`Đã thu hồi token ${token.tokenPrefix}.`);
      forget(token.id);
      return true;
    } catch (requestError) {
      setError(actionErrorMessage(requestError, "Không thu hồi được token."));
      return false;
    } finally {
      setBusyId(null);
    }
  }, [forget]);

  return (
    <section className="space-y-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <p className="text-sm text-neutral-500">
          Mỗi dòng gom tất cả lượt cấp token của <strong>một người đọc cho một cuốn sách</strong>. Bấm vào dòng để xem
          từng token, hồ sơ hành vi, IP và vị trí thiết bị. Có ảnh bị lộ thì bắt đầu từ trang <strong>Truy vết rò rỉ</strong>.
        </p>
        {bookId && <span className="rounded-full bg-amber-50 px-3 py-1 text-sm font-medium text-amber-800">Đang lọc theo sách</span>}
      </div>

      <div className="flex gap-2" role="tablist" aria-label="Chế độ xem">
        <button type="button" role="tab" aria-selected={tab === "groups"} onClick={() => setTab("groups")} className={tabClass(tab === "groups")}>
          Người đọc × sách
        </button>
        <button type="button" role="tab" aria-selected={tab === "lookup"} onClick={() => setTab("lookup")} className={tabClass(tab === "lookup")}>
          Tra cứu token
        </button>
        <button type="button" role="tab" aria-selected={tab === "ai"} onClick={() => setTab("ai")} className={`inline-flex items-center gap-1.5 ${tabClass(tab === "ai")}`}>
          <Sparkles className="size-4" /> Dự đoán AI (Tạm)
        </button>
      </div>

      {notice && <p role="status" className="rounded-lg bg-emerald-50 p-3 text-sm text-emerald-800">{notice}</p>}
      {error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      {tab === "ai"
        ? <AiLeakPredictorPanel bookId={bookId} />
        : tab === "groups"
          ? <GroupsTab key={linkedQuery} bookId={bookId} initialQuery={linkedQuery} activity={activity} busyId={busyId} onRevoke={revoke} />
          : <LookupTab linkedTokenId={linkedTokenId} activity={activity} busyId={busyId} onRevoke={revoke} />}
    </section>
  );
}
