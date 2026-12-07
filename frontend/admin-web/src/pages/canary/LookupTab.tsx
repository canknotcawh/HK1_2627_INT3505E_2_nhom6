import { useEffect, useState } from "react";
import type { FormEvent } from "react";
import { Link } from "react-router-dom";
import { History, LoaderCircle, ScanSearch, Search, ShieldCheck, ShieldOff } from "lucide-react";
import apiClient from "../../lib/api-client";
import { actionErrorMessage } from "../../lib/http-errors";
import { ActivityPanel } from "./ActivityPanel";
import { formatDateTime, inputClass } from "./shared";
import type { LookupResult, TokenSummary } from "./shared";
import type { TokenActivity } from "./useTokenActivity";

/** Tab "Tra cứu token": tìm theo URL, token, mã CNR, email hoặc tên sách; mở sẵn khi vào từ `?tokenId=`. */
export function LookupTab({ linkedTokenId, activity, busyId, onRevoke }: {
  linkedTokenId: string | null;
  activity: TokenActivity;
  busyId: string | null;
  onRevoke: (token: TokenSummary) => Promise<boolean>;
}) {
  const [value, setValue] = useState(linkedTokenId ?? "");
  const [result, setResult] = useState<LookupResult | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  useEffect(() => {
    if (!linkedTokenId) return;
    const request = new AbortController();
    apiClient.get<LookupResult>("/admin/canary-tokens/matches", { params: { value: linkedTokenId }, signal: request.signal })
      .then(response => setResult(response.data))
      .catch(requestError => {
        if (!request.signal.aborted) setError(actionErrorMessage(requestError, "Không tra cứu được token."));
      });
    return () => request.abort();
  }, [linkedTokenId]);

  const search = async (event: FormEvent) => {
    event.preventDefault();
    if (!value.trim()) return;
    setBusy(true);
    setError(null);
    setResult(null);
    try {
      const response = await apiClient.get<LookupResult>("/admin/canary-tokens/matches", { params: { value: value.trim() } });
      setResult(response.data);
    } catch (requestError) {
      setError(actionErrorMessage(requestError, "Không tra cứu được token."));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="space-y-4">
      <form onSubmit={search} className="flex flex-wrap gap-2 rounded-xl border border-gray-100 bg-white p-4">
        <input value={value} onChange={event => setValue(event.target.value)}
          placeholder="Mã CNR trên ảnh, token cnr_…, URL /reader/files/cnr_…, email hoặc tên sách"
          className={inputClass + " min-w-64 flex-1"} />
        <button type="submit" disabled={busy}
          className="inline-flex h-10 items-center gap-1.5 rounded-lg bg-primary px-4 text-sm font-semibold text-white disabled:opacity-50">
          {busy ? <LoaderCircle className="size-4 animate-spin" /> : <Search className="size-4" />} Tra cứu
        </button>
      </form>

      {error && <p role="alert" className="rounded-lg bg-red-50 p-3 text-sm text-red-800">{error}</p>}

      {result && !result.matched && (
        <p className="rounded-lg bg-amber-50 p-3 text-sm text-amber-800">
          Không tìm thấy token. Kiểm tra lại mã (ít nhất 6 ký tự), hoặc token có thể đã bị xoá theo thời hạn lưu trữ.
        </p>
      )}

      {result?.matched && (
        <div className="space-y-3 rounded-xl border border-gray-100 bg-white p-4">
          <div className="flex items-center gap-2 text-sm font-semibold text-gray-800">
            <ShieldCheck className="size-4 text-emerald-600" /> Khớp theo {result.matchType}
          </div>
          {result.signals.length > 0 && (
            <ul className="list-inside list-disc text-sm text-neutral-600">
              {result.signals.map(signal => <li key={signal}>{signal}</li>)}
            </ul>
          )}
          {result.tokens.map(token => (
            <div key={token.id} className="rounded-lg border border-gray-100 bg-neutral-50/60 p-3 text-sm">
              <div className="font-mono text-sm text-gray-700">{token.tokenPrefix}…</div>
              <div className="mt-1 text-gray-800">{token.book.title}</div>
              <div className="text-neutral-600">{token.user.email} · {token.user.fullName}</div>
              <div className="mt-1 text-sm text-neutral-500">
                Cấp: {formatDateTime(token.issuedAt)} · Hết hạn: {formatDateTime(token.expiresAt)} ·
                Lượt đọc: {token.accessCount} · IP khác nhau: {token.distinctIpCount} · Trạng thái: {token.status}
              </div>
              <div className="mt-2 flex flex-wrap gap-2">
                <button type="button" onClick={() => void activity.toggle(token)}
                  className="inline-flex items-center gap-1.5 rounded-md border border-gray-200 px-2.5 py-1.5 text-sm font-medium text-gray-700 hover:bg-white">
                  <History className="size-3.5" /> {activity.openTokenId === token.id ? "Ẩn hồ sơ hành vi" : "Xem hồ sơ hành vi"}
                </button>
                <Link to={`/admin/logs?tokenId=${token.id}`}
                  className="inline-flex items-center gap-1.5 rounded-md border border-gray-200 px-2.5 py-1.5 text-sm font-medium text-gray-700 hover:bg-white">
                  <ScanSearch className="size-3.5" /> Phiên preview và ảnh leak
                </Link>
                {token.status !== "REVOKED" && (
                  <button type="button" disabled={busyId === token.id} onClick={() => void onRevoke(token)}
                    className="inline-flex items-center gap-1.5 rounded-md border border-red-200 px-2.5 py-1.5 text-sm font-medium text-red-700 hover:bg-red-50 disabled:opacity-50">
                    <ShieldOff className="size-3.5" /> Thu hồi ngay
                  </button>
                )}
              </div>
              {activity.openTokenId === token.id && <div className="mt-2"><ActivityPanel token={token} activity={activity} /></div>}
            </div>
          ))}
        </div>
      )}
    </div>
  );
}
