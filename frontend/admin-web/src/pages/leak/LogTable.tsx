import { Link } from "react-router-dom";
import { ReaderName } from "./ReaderName";
import { dateTime } from "./types";
import type { PreviewLog } from "./types";

export function LogTable({ logs, label }: { logs: PreviewLog[]; label: string }) {
  return (
    <div className="overflow-x-auto">
      <table aria-label={label} className="w-full text-left text-sm">
        <thead className="border-y border-border bg-muted/50 text-muted-foreground">
          <tr>
            <th scope="col" className="px-4 py-3 font-medium">Sách</th>
            <th scope="col" className="px-4 py-3 font-medium">Mã phiên</th>
            <th scope="col" className="px-4 py-3 font-medium">Người đọc</th>
            <th scope="col" className="px-4 py-3 font-medium">Hồ sơ hành vi</th>
            <th scope="col" className="px-4 py-3 font-medium">Thời điểm mở</th>
            <th scope="col" className="px-4 py-3 font-medium">Hết hạn đọc</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-border">
          {logs.map(log => (
            <tr key={log.fingerprint}>
              <th scope="row" className="min-w-40 px-4 py-3 font-medium">{log.bookTitle}</th>
              <td className="whitespace-nowrap px-4 py-3 font-mono text-sm">{log.fingerprint}</td>
              <td className="min-w-32 px-4 py-3"><ReaderName log={log} /></td>
              <td className="whitespace-nowrap px-4 py-3">
                {log.canaryTokenId ? (
                  <Link className="font-mono text-sm text-primary underline underline-offset-2"
                    to={`/admin/canary?tokenId=${log.canaryTokenId}`}>{log.canaryCode ?? "Xem"}</Link>
                ) : <span className="text-muted-foreground">—</span>}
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
