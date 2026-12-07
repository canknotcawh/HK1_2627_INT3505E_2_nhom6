import { useState } from "react";
import { Outlet } from "react-router-dom";
import NavBar from "./NavBar";
import Sidebar from "./Sidebar";

/** Khung chung: thanh bên trái + header (tìm kiếm, tài khoản) + nội dung. hideSidebar dùng cho landing page: bỏ cả sidebar lẫn header. */
export default function AppShell({ fullBleed = false, hideSidebar = false }: { fullBleed?: boolean; hideSidebar?: boolean }) {
    const [drawer, setDrawer] = useState(false);
    return (
        <div className="flex min-h-screen">
            {!hideSidebar && <Sidebar mobileOpen={drawer} onClose={() => setDrawer(false)} />}
            <div className="min-w-0 flex-1">
                {!hideSidebar && <NavBar onMenu={() => setDrawer(true)} />}
                <main className={fullBleed ? "overflow-x-clip" : "p-4 md:p-8"}>
                    <Outlet />
                </main>
            </div>
        </div>
    );
}
