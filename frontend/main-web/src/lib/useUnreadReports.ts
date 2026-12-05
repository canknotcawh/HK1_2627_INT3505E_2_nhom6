import { useEffect, useState } from "react";
import { useLocation } from "react-router-dom";
import { COMPLAINTS_SEEN_EVENT, fetchUnreadComplaintCount } from "./complaints";

/** Số kết quả báo cáo rò rỉ độc giả chưa xem: tải khi đăng nhập, khi đổi trang và về 0 ngay khi vừa xem xong. */
export function useUnreadReports(enabled: boolean): number {
    const { pathname } = useLocation();
    const [count, setCount] = useState(0);
    useEffect(() => {
        if (!enabled) return;
        let cancelled = false;
        fetchUnreadComplaintCount().then((n) => { if (!cancelled) setCount(n); }).catch(() => undefined);
        const onSeen = () => setCount(0);
        window.addEventListener(COMPLAINTS_SEEN_EVENT, onSeen);
        return () => { cancelled = true; window.removeEventListener(COMPLAINTS_SEEN_EVENT, onSeen); };
    }, [enabled, pathname]);
    return enabled ? count : 0;
}
