import { useLocation } from "react-router-dom";
import AppShell from "./AppShell";

export default function PublicLayout() {
    const { pathname } = useLocation();
    // The landing and book detail pages draw edge-to-edge backgrounds and manage their own containers.
    return <AppShell fullBleed={pathname === "/" || pathname.startsWith("/books/")} hideSidebar={pathname === "/"} />;
}
