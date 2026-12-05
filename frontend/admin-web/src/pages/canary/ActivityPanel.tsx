import { LoaderCircle, MapPin, MousePointerClick } from "lucide-react";
import { formatDateTime, locationLabel, outcomeStyles, readingEventLabels, readingEventStyles, suspiciousReason } from "./shared";
import type { TokenActivity } from "./useTokenActivity";
import type { TokenSummary } from "./shared";

const headCell = "py-1.5 pr-3 font-medium";

/** Hồ sơ hành vi của một token: lượt truy cập kèm vị trí, và chuỗi sự kiện đọc theo thời gian. */
export function ActivityPanel({ token, activity }: { token: TokenSummary; activity: TokenActivity }) {
  const accessRows = activity.accesses[token.id] ?? [];
  const eventRows = activity.events[token.id] ?? [];
  const suspicious = eventRows.filter(row => row.event === "SUSPICIOUS").length;

  return (
    <div className="rounded-lg border border-gray-200 bg-white p-3">
      <div className="mb-2 flex items-center gap-1.5 text-sm font-semibold uppercase tracking-wide text-neutral-500">
        <MapPin className="size-3.5" /> Lịch sử truy cập và vị trí thiết bị
      </div>
      {activity.error && <p role="alert" className="mb-2 rounded-md bg-red-50 p-2 text-sm text-red-800">{activity.error}</p>}
      {activity.loading && !activity.accesses[token.id] ? (
        <p className="py-4 text-center text-sm text-neutral-500"><LoaderCircle className="mr-1 inline size-3.5 animate-spin" />Đang tải…</p>
      ) : accessRows.length === 0 ? (
        <p className="py-4 text-center text-sm text-neutral-500">Token này chưa có lượt truy cập nào.</p>
      ) : (
        <table className="w-full text-left text-sm">
          <thead className="text-xs uppercase tracking-wide text-neutral-500">
            <tr>
              <th className={headCell}>Thời điểm</th><th className={headCell}>IP</th><th className={headCell}>Vị trí</th>
              <th className={headCell}>Nhà mạng</th><th className={headCell}>Kết quả</th>
            </tr>
          </thead>
          <tbody className="divide-y divide-gray-100">
            {accessRows.map(row => (
              <tr key={row.id}>
                <td className="py-2 pr-3 whitespace-nowrap text-neutral-600">{formatDateTime(row.accessedAt)}</td>
                <td className="py-2 pr-3 font-mono text-gray-800">
                  {row.ipAddress ?? "—"}
                  {row.location?.ipVersion && <span className="ml-1 text-xs text-neutral-500">{row.location.ipVersion}</span>}
                </td>
                <td className="py-2 pr-3 text-neutral-700">
                  {locationLabel(row.location)}
                  {row.location?.latitude != null && row.location?.longitude != null && (
                    <span className="ml-1 text-xs text-neutral-500">
                      {row.location.latitude.toFixed(2)}, {row.location.longitude.toFixed(2)}
                    </span>
                  )}
                </td>
                <td className="py-2 pr-3 text-neutral-600">{row.location?.isp ?? "—"}</td>
                <td className={`py-2 pr-3 font-medium ${outcomeStyles[row.outcome]}`}>{row.outcome}</td>
              </tr>
            ))}
          </tbody>
        </table>
      )}

      <div className="mt-3 border-t border-gray-100 pt-2">
        <div className="mb-1.5 flex flex-wrap items-center gap-1.5 text-sm font-semibold uppercase tracking-wide text-neutral-500">
          <MousePointerClick className="size-3.5" /> Hành vi trên bản đọc
          {suspicious > 0 && (
            <span className="rounded-full bg-amber-50 px-2 py-0.5 text-xs font-medium normal-case text-amber-800">
              {suspicious} đáng ngờ
            </span>
          )}
        </div>
        {eventRows.length === 0 ? (
          <p className="py-2 text-sm text-neutral-500">Chưa ghi nhận hành vi nào (mở / đóng / tải lại) trên bản đọc.</p>
        ) : (
          <table className="w-full text-left text-sm">
            <thead className="text-xs uppercase tracking-wide text-neutral-500">
              <tr>
                <th className={headCell}>Thời điểm</th><th className={headCell}>Hành vi</th>
                <th className={headCell}>Chi tiết</th><th className="py-1.5 font-medium">IP</th>
              </tr>
            </thead>
            <tbody className="divide-y divide-gray-100">
              {eventRows.map(row => (
                <tr key={row.id}>
                  <td className="py-2 pr-3 whitespace-nowrap text-neutral-600">{formatDateTime(row.occurredAt)}</td>
                  <td className="py-2 pr-3">
                    <span className={`rounded-full px-2 py-0.5 text-xs font-medium ${readingEventStyles[row.event]}`}>
                      {readingEventLabels[row.event]}
                    </span>
                  </td>
                  <td className="py-2 pr-3 text-neutral-600">{row.detail ? suspiciousReason(row.detail) : "—"}</td>
                  <td className="py-2 font-mono text-gray-800">{row.ipAddress ?? "—"}</td>
                </tr>
              ))}
            </tbody>
          </table>
        )}
      </div>
    </div>
  );
}
