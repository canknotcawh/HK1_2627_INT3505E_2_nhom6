import { useEffect } from "react";
import { isScreenshotShortcut, reportSecurityEvent } from "../../lib/security-events";

export default function ShortcutBlock() {
  useEffect(() => {
    const handleContextMenu = (e: MouseEvent) => {
      e.preventDefault();
      reportSecurityEvent({
        eventType: "CONTEXT_MENU_BLOCKED",
        severity: "LOW",
        details: "Right-click context menu blocked",
      });
    };

    // Win+Shift+S do hệ điều hành xử lý, trình duyệt thường không nhận được phím S.
    // Chỉ còn thấy Win và Shift được giữ cùng lúc, rồi cửa sổ mất focus khi lớp phủ cắt màn hình bật lên.
    let winShiftAt = 0;
    const SNIP_WINDOW_MS = 2000;

    const handleBlur = () => {
      if (winShiftAt && Date.now() - winShiftAt < SNIP_WINDOW_MS) {
        winShiftAt = 0;
        reportSecurityEvent({
          eventType: "SCREENSHOT_ATTEMPT",
          severity: "HIGH",
          details: "Win+Shift rồi mất focus: nghi dùng Snipping Tool (Win+Shift+S)",
        });
      }
    };

    const handleKeyDown = (e: KeyboardEvent) => {
      if ((e.key === "Meta" && e.shiftKey) || (e.key === "Shift" && e.metaKey)) {
        winShiftAt = Date.now();
        reportSecurityEvent({
          eventType: "SCREENSHOT_ATTEMPT",
          severity: "MEDIUM",
          details: "Win/Cmd+Shift được giữ cùng lúc (có thể là Win+Shift+S)",
        });
        return;
      }

      if (e.key === "F12") {
        e.preventDefault();
        reportSecurityEvent({
          eventType: "SHORTCUT_BLOCKED",
          severity: "MEDIUM",
          details: "Blocked shortcut: F12",
        });
        return;
      }

      if (isScreenshotShortcut(e)) {
        e.preventDefault();
        reportSecurityEvent({
          eventType: "SCREENSHOT_ATTEMPT",
          severity: "HIGH",
          details: `Screenshot shortcut detected: Win/Cmd+Shift+${e.key.toUpperCase()}`,
        });
        return;
      }

      const ctrlOrMeta = e.ctrlKey || e.metaKey;

      if (ctrlOrMeta && ["s", "S", "p", "P", "u", "U"].includes(e.key)) {
        e.preventDefault();
        reportSecurityEvent({
          eventType: "SHORTCUT_BLOCKED",
          severity: "MEDIUM",
          details: `Blocked shortcut: Ctrl/Cmd+${e.key.toUpperCase()}`,
        });
        return;
      }

      if (ctrlOrMeta && e.shiftKey && ["i", "I", "j", "J", "c", "C"].includes(e.key)) {
        e.preventDefault();
        reportSecurityEvent({
          eventType: "SHORTCUT_BLOCKED",
          severity: "MEDIUM",
          details: `Blocked shortcut: Ctrl/Cmd+Shift+${e.key.toUpperCase()}`,
        });
        return;
      }

      if (e.key === "PrintScreen") {
        e.preventDefault();
        navigator.clipboard?.writeText?.("").catch(() => {});
        const combo = e.metaKey ? "Win+PrintScreen" : e.altKey ? "Alt+PrintScreen" : "PrintScreen";
        reportSecurityEvent({
          eventType: "SCREENSHOT_ATTEMPT",
          severity: "HIGH",
          details: `Screenshot key detected: ${combo}`,
        });
        return;
      }
    };

    const handleKeyUp = (e: KeyboardEvent) => {
      if (e.key === "PrintScreen") {
        e.preventDefault();
        navigator.clipboard?.writeText?.("").catch(() => {});
        const combo = e.metaKey ? "Win+PrintScreen" : e.altKey ? "Alt+PrintScreen" : "PrintScreen";
        reportSecurityEvent({
          eventType: "SCREENSHOT_ATTEMPT",
          severity: "HIGH",
          details: `Screenshot key detected: ${combo}`,
        });
      }
    };

    const handleBeforePrint = () => {
      reportSecurityEvent({
        eventType: "PRINT_ATTEMPT",
        severity: "HIGH",
        details: "Browser print dialog triggered (beforeprint)",
      });
    };

    window.addEventListener("contextmenu", handleContextMenu, { capture: true });
    window.addEventListener("keydown", handleKeyDown, { capture: true });
    window.addEventListener("keyup", handleKeyUp, { capture: true });
    window.addEventListener("beforeprint", handleBeforePrint);
    window.addEventListener("blur", handleBlur);

    return () => {
      window.removeEventListener("contextmenu", handleContextMenu, { capture: true });
      window.removeEventListener("keydown", handleKeyDown, { capture: true });
      window.removeEventListener("keyup", handleKeyUp, { capture: true });
      window.removeEventListener("beforeprint", handleBeforePrint);
      window.removeEventListener("blur", handleBlur);
    };
  }, []);

  return null;
}

