import { useEffect, useState } from "react";
import { Link, useLocation } from "react-router-dom";
import {
    Clock, Compass, Home, LayoutDashboard, Library, MessageSquareWarning, PanelLeftClose, PanelLeftOpen, Tags, X,
} from "lucide-react";
import { useAuth } from "../../contexts/AuthContext";
import { useUnreadReports } from "../../lib/useUnreadReports";

const STORAGE_KEY = "lms.sidebar.collapsed";

const itemClass = (active: boolean, collapsed: boolean) =>
    `group relative flex h-10 w-full items-center gap-3 rounded-lg px-3 text-sm font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary ${
        collapsed ? "justify-center px-0" : ""
    } ${active ? "bg-accent text-accent-foreground" : "text-foreground/75 hover:bg-muted hover:text-foreground"}`;

function Badge({ count, collapsed }: { count: number; collapsed: boolean }) {
    if (count <= 0) return null;
    return collapsed
        ? <span aria-label={`${count} mới`} className="absolute right-2 top-1.5 size-2.5 rounded-full bg-primary" />
        : <span className="ml-auto rounded-full bg-primary px-2 py-0.5 text-xs font-semibold text-primary-foreground">{count}</span>;
}

/** Thanh điều hướng bên trái: thu gọn được trên màn lớn, là ngăn kéo trên màn nhỏ. */
export default function Sidebar({ mobileOpen, onClose }: { mobileOpen: boolean; onClose: () => void }) {
    const { role } = useAuth();
    const { pathname, search } = useLocation();
    const isMember = role === "user" || role === "admin";
    const unread = useUnreadReports(isMember);

    const [collapsed, setCollapsed] = useState(() => localStorage.getItem(STORAGE_KEY) === "1");
    // Ngăn kéo trên màn nhỏ luôn hiện đủ chữ
    const compact = collapsed && !mobileOpen;

    useEffect(() => { localStorage.setItem(STORAGE_KEY, collapsed ? "1" : "0"); }, [collapsed]);
    useEffect(() => { onClose(); }, [pathname, search]); // eslint-disable-line react-hooks/exhaustive-deps

    const activeCategory = pathname === "/search" ? new URLSearchParams(search).get("category") : null;
    const genreActive = pathname.startsWith("/categories") || activeCategory !== null;
    const home = isMember ? { to: "/dashboard", label: "Tổng quan", icon: LayoutDashboard } : { to: "/", label: "Trang chủ", icon: Home };
    const HomeIcon = home.icon;

    const link = (to: string, label: string, Icon: typeof Home, active: boolean, extra?: React.ReactNode) => (
        <Link to={to} title={compact ? label : undefined} aria-current={active ? "page" : undefined} className={itemClass(active, compact)}>
            <Icon className="size-[18px] shrink-0" aria-hidden="true" />
            {!compact && <span className="truncate">{label}</span>}
            {extra}
        </Link>
    );

    return (
        <>
            {mobileOpen && <div className="fixed inset-0 z-40 bg-black/40 lg:hidden" onClick={onClose} aria-hidden="true" />}
            <aside
                aria-label="Điều hướng chính"
                // Bấm vào vùng trống bất kỳ của thanh bên để mở/thu gọn; bấm vào liên kết hay nút thì không.
                onClick={(e) => {
                    if (!window.matchMedia("(min-width: 1024px)").matches) return;
                    if ((e.target as HTMLElement).closest("a, button")) return;
                    setCollapsed((c) => !c);
                }}
                className={`fixed inset-y-0 left-0 z-50 flex w-64 flex-col cursor-pointer border-r border-border bg-card transition-transform lg:sticky lg:top-0 lg:z-30 lg:h-screen lg:translate-x-0 lg:transition-[width] ${
                    mobileOpen ? "translate-x-0" : "-translate-x-full"
                } ${collapsed ? "lg:w-[68px]" : "lg:w-64"}`}
            >
                <div className={`flex h-16 shrink-0 items-center ${compact ? "justify-center" : "justify-between px-4"}`}>
                    <Link to={isMember ? "/dashboard" : "/"} className="flex items-center gap-2" aria-label="Thư viện điện tử">
                        <span className="rounded-lg bg-primary p-1.5"><Library className="size-5 text-primary-foreground" aria-hidden="true" /></span>
                        {!compact && <span className="text-lg font-bold tracking-tight">Thư viện điện tử</span>}
                    </Link>
                    {mobileOpen && <button type="button" onClick={onClose} aria-label="Đóng menu" className="rounded-lg p-1.5 hover:bg-muted lg:hidden"><X className="size-5" /></button>}
                </div>

                <nav className="flex-1 space-y-1 overflow-y-auto p-3">
                    {link(home.to, home.label, HomeIcon, pathname === home.to)}
                    {isMember && link("/explore", "Khám phá", Compass, pathname === "/explore")}
                    {isMember && link("/history", "Lịch sử", Clock, pathname === "/history")}

                    {link("/categories", "Thể loại", Tags, genreActive)}

                    <div className="my-2 border-t border-border" />
                    {link("/complaint", "Báo cáo rò rỉ", MessageSquareWarning, pathname.startsWith("/complaint"), <Badge count={unread} collapsed={compact} />)}
                </nav>

                <div className="hidden shrink-0 border-t border-border p-3 lg:block">
                    <button type="button" onClick={() => setCollapsed((c) => !c)} aria-label={collapsed ? "Mở rộng thanh bên" : "Thu gọn thanh bên"}
                        className={`${itemClass(false, collapsed)} text-muted-foreground`}>
                        {collapsed ? <PanelLeftOpen className="size-[18px]" /> : <><PanelLeftClose className="size-[18px]" /><span>Thu gọn</span></>}
                    </button>
                </div>
            </aside>
        </>
    );
}
