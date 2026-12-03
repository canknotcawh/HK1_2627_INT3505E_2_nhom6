import { Link } from "react-router-dom";
import type { PreviewLog } from "./types";

export function ReaderName({ log }: { log: PreviewLog }) {
  return log.userId && log.readerName ? (
    <Link className="wrap-anywhere text-primary underline underline-offset-2" to={`/admin/users/${log.userId}`}>
      {log.readerName}
    </Link>
  ) : <span className="text-muted-foreground" title={log.userId ?? undefined}>
    {log.userId ? "Tài khoản không còn tồn tại" : "Khách"}
  </span>;
}
