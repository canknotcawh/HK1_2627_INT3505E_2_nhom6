import { Clock, ShieldCheck, XCircle } from "lucide-react";
import type { ComplaintLookup } from "../../lib/complaints";

const dateTime = new Intl.DateTimeFormat("vi-VN", { dateStyle: "short", timeStyle: "short" });

export function StatusCard({ result }: { result: ComplaintLookup }) {
    const meta = {
        PENDING: { icon: Clock, tone: "text-amber-700 bg-amber-50", title: "Đang chờ quản trị viên xem xét" },
        CONFIRMED: { icon: ShieldCheck, tone: "text-primary bg-accent", title: "Đã xác nhận và đang xử lý" },
        DISMISSED: { icon: XCircle, tone: "text-muted-foreground bg-muted", title: "Chưa đủ cơ sở để xác nhận rò rỉ" },
    }[result.status];
    const Icon = meta.icon;
    return (
        <div className="mt-4 rounded-xl border border-border p-4" role="status">
            <p className={`inline-flex items-center gap-2 rounded-lg px-3 py-1.5 text-sm font-semibold ${meta.tone}`}>
                <Icon className="size-4" aria-hidden="true" /> {meta.title}
            </p>
            <p className="mt-3 text-sm text-muted-foreground">
                Mã <span className="font-mono font-semibold text-foreground">{result.code}</span> · gửi lúc{" "}
                {dateTime.format(new Date(result.createdAt))}
                {result.resolvedAt && <> · xử lý lúc {dateTime.format(new Date(result.resolvedAt))}</>}
            </p>
            {result.adminResponse && (
                <div className="mt-3 rounded-lg bg-muted p-3 text-sm">
                    <p className="text-xs font-semibold text-muted-foreground">Phản hồi của quản trị viên</p>
                    <p className="mt-1 whitespace-pre-line">{result.adminResponse}</p>
                </div>
            )}
        </div>
    );
}
