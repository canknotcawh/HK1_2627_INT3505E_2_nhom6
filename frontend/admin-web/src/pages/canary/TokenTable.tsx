import { Fragment } from "react";
import { Link } from "react-router-dom";
import { AlertTriangle, History, LoaderCircle, ScanSearch, ShieldOff } from "lucide-react";
import { ActivityPanel } from "./ActivityPanel";
import { formatDateTime, statusStyles } from "./shared";
import type { TokenActivity } from "./useTokenActivity";
import type { TokenSummary } from "./shared";

const headCell = "py-1.5 pr-3 font-medium";

/** Bảng các token của một nhóm người đọc × sách; mỗi dòng mở được hồ sơ hành vi. */
export function TokenTable({ tokens, activity, busyId, onRevoke }: {
  tokens: TokenSummary[];
  activity: TokenActivity;
  busyId: string | null;
  onRevoke: (token: TokenSummary) => void;
}) {
  return (
    <table className="w-full text-left text-sm">
      <thead className="text-xs uppercase tracking-wide text-neutral-400">
        <tr>
          <th className={headCell}>Mã</th><th className={headCell}>Mục đích</th><th className={headCell}>Cấp lúc</th>
          <th className={headCell}>Hết hạn</th><th className={headCell}>Lượt / IP</th><th className={headCell}>Trạng thái</th>
          <th className="py-1.5 text-right font-medium">Thao tác</th>
        </tr>
      </thead>
      <tbody className="divide-y divide-gray-100">
        {tokens.map(token => {
          const open = activity.openTokenId === token.id;
          return (
            <Fragment key={token.id}>
              <tr>
                <td className="py-2 pr-3 font-mono text-gray-700">{token.tokenPrefix}…</td>
                <td className="py-2 pr-3 text-neutral-600">{token.purpose === "READ" ? "Đọc đầy đủ" : "Xem trước"}</td>
                <td className="py-2 pr-3 whitespace-nowrap text-neutral-600">{formatDateTime(token.issuedAt)}</td>
                <td className="py-2 pr-3 whitespace-nowrap text-neutral-600">{formatDateTime(token.expiresAt)}</td>
                <td className="py-2 pr-3 text-neutral-600">
                  {token.accessCount} / {token.distinctIpCount}
                  {token.distinctIpCount > 1 && <AlertTriangle className="ml-1 inline size-3 text-amber-600" aria-label="Nhiều IP" />}
                </td>
                <td className="py-2 pr-3">
                  <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${statusStyles[token.status]}`}>{token.status}</span>
                </td>
                <td className="py-2">
                  <div className="flex justify-end gap-1.5">
                    <button type="button" onClick={() => void activity.toggle(token)}
                      className={`rounded-md border p-1 hover:bg-neutral-100 ${open ? "border-gray-300 bg-neutral-100 text-gray-800" : "border-gray-200 text-gray-600"}`}
                      aria-label={`Hồ sơ hành vi ${token.tokenPrefix}`} aria-expanded={open}>
                      <History className="size-3.5" />
                    </button>
                    <Link to={`/admin/logs?tokenId=${token.id}`}
                      className="rounded-md border border-gray-200 p-1 text-gray-600 hover:bg-neutral-100"
                      aria-label={`Phiên preview của ${token.tokenPrefix}`} title="Phiên preview gắn với token này">
                      <ScanSearch className="size-3.5" />
                    </Link>
                    {token.status !== "REVOKED" && (
                      <button type="button" disabled={busyId === token.id} onClick={() => onRevoke(token)}
                        className="rounded-md border border-gray-200 p-1 text-red-700 hover:bg-red-50 disabled:opacity-50"
                        aria-label={`Thu hồi ${token.tokenPrefix}`}>
                        {busyId === token.id ? <LoaderCircle className="size-3.5 animate-spin" /> : <ShieldOff className="size-3.5" />}
                      </button>
                    )}
                  </div>
                </td>
              </tr>
              {open && (
                <tr><td colSpan={7} className="pb-3"><ActivityPanel token={token} activity={activity} /></td></tr>
              )}
            </Fragment>
          );
        })}
      </tbody>
    </table>
  );
}
