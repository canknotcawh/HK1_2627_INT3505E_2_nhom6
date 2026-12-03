import { useCallback, useEffect, useMemo, useState } from "react";
import { isAxiosError } from "axios";
import apiClient from "../../lib/api-client";
import { actionErrorMessage } from "../../lib/http-errors";
import { lookupLegacyImage, prepareEvidence } from "./api";
import { logPath } from "./types";
import type { Analysis, LeakResult, PreviewLog } from "./types";

type Evidence = { result: Analysis; uploadedImage: Blob };
type Leak = { result: LeakResult; uploadedImage: Blob };

const lookupFailed = "Tra cứu thất bại. Vui lòng thử lại.";

/**
 * Toàn bộ vòng đời của một lần tra ảnh: chọn ảnh, dán từ clipboard, đọc QR, chấm V6, tra dấu cũ.
 * Trang chỉ còn lo hiển thị.
 */
export function useImageLookup() {
  const [staged, setStaged] = useState<File | null>(null);
  const [lookingUp, setLookingUp] = useState(false);
  const [checkingV6, setCheckingV6] = useState(false);
  const [error, setError] = useState("");
  const [match, setMatch] = useState<PreviewLog>();
  const [evidence, setEvidence] = useState<Evidence>();
  const [leak, setLeak] = useState<Leak>();

  const resetResults = useCallback(() => {
    setMatch(undefined);
    setEvidence(undefined);
    setLeak(undefined);
    setError("");
  }, []);

  const stageImage = useCallback((file: File) => {
    setStaged(file);
    resetResults();
  }, [resetResults]);

  const clearStaged = useCallback(() => setStaged(null), []);

  const stagedUrl = useMemo(() => staged ? URL.createObjectURL(staged) : "", [staged]);
  useEffect(() => () => { if (stagedUrl) URL.revokeObjectURL(stagedUrl); }, [stagedUrl]);

  const lookup = useCallback(async (file: File) => {
    if (lookingUp) return;
    resetResults();
    setLookingUp(true);
    try {
      const upload = await prepareEvidence(file).catch(() => null);
      if (!upload) {
        setError("Không đọc được ảnh này. Hãy kiểm tra tệp hoặc thử ảnh PNG, JPG hay WebP.");
        return;
      }
      const { data } = await apiClient.post<Analysis>(logPath + "/analyze-image", upload, {
        headers: { "Content-Type": upload.type },
      }).catch(requestError => {
        // Backend cũ chưa có endpoint phân tích: rơi xuống đường tra cũ.
        if (isAxiosError<{ code?: string }>(requestError) && requestError.response &&
            (requestError.response.status === 404 || requestError.response.status === 405) && !requestError.response.data?.code) {
          return { data: null };
        }
        throw requestError;
      });
      if (data?.session || data?.status === "CONFLICT") {
        setEvidence({ result: data, uploadedImage: upload });
      } else if (data) {
        setCheckingV6(true);
        const { data: checked } = await apiClient.post<LeakResult>(logPath + "/check-leak", upload, {
          headers: { "Content-Type": upload.type },
          timeout: 1_050_000,
        });
        setLeak({ result: checked, uploadedImage: upload });
      } else {
        setMatch(await lookupLegacyImage(upload));
      }
    } catch (requestError) {
      setError(actionErrorMessage(requestError, lookupFailed));
    } finally {
      setCheckingV6(false);
      setLookingUp(false);
    }
  }, [lookingUp, resetResults]);

  const lookupLegacy = useCallback(async (image: Blob) => {
    setLookingUp(true);
    setError("");
    try {
      setMatch(await lookupLegacyImage(image));
      setEvidence(undefined);
    } catch (requestError) {
      setError(actionErrorMessage(requestError, "Không tìm được dấu nhận diện cũ."));
    } finally {
      setLookingUp(false);
    }
  }, []);

  /** Đọc ảnh trực tiếp từ clipboard bằng nút bấm (cần quyền của trình duyệt). */
  const pasteFromClipboard = useCallback(async () => {
    try {
      for (const item of await navigator.clipboard.read()) {
        const type = item.types.find(value => value.startsWith("image/"));
        if (!type) continue;
        const blob = await item.getType(type);
        stageImage(new File([blob], `clipboard-${Date.now()}.png`, { type }));
        return;
      }
      setError("Clipboard chưa có ảnh. Hãy chụp hoặc sao chép ảnh rồi thử lại.");
    } catch {
      setError("Trình duyệt không cho đọc clipboard. Hãy bấm vào trang rồi dán bằng Ctrl+V.");
    }
  }, [stageImage]);

  // Enter xác nhận tra cứu khi đã có ảnh chờ và con trỏ không nằm trong ô nhập.
  useEffect(() => {
    if (!staged || lookingUp) return;
    function confirmWithEnter(event: KeyboardEvent) {
      const target = event.target;
      const typing = target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement
        || target instanceof HTMLSelectElement || target instanceof HTMLButtonElement;
      if (event.key === "Enter" && !typing && staged) void lookup(staged);
    }
    window.addEventListener("keydown", confirmWithEnter);
    return () => window.removeEventListener("keydown", confirmWithEnter);
  }, [staged, lookingUp, lookup]);

  // Ctrl+V ở bất cứ đâu trên trang đều nhận ảnh trong clipboard.
  useEffect(() => {
    function pasteImage(event: ClipboardEvent) {
      const data = event.clipboardData;
      if (!data) return;
      const target = event.target;
      if (target instanceof HTMLInputElement || target instanceof HTMLTextAreaElement) {
        // Cho phép dán chữ bình thường vào ô nhập; chỉ chặn khi clipboard có ảnh.
        if (!Array.from(data.items).some(item => item.type.startsWith("image/"))) return;
      }
      // Ảnh chụp màn hình thường có trong items nhưng không có trong files.
      const file = Array.from(data.files).find(item => item.type.startsWith("image/"))
        ?? Array.from(data.items).filter(item => item.kind === "file" && item.type.startsWith("image/"))
          .map(item => item.getAsFile()).find((item): item is File => item !== null);
      if (!file) return;
      event.preventDefault();
      stageImage(file.name ? file : new File([file], `clipboard-${Date.now()}.png`, { type: file.type }));
    }
    window.addEventListener("paste", pasteImage);
    return () => window.removeEventListener("paste", pasteImage);
  }, [stageImage]);

  return {
    staged, stagedUrl, stageImage, clearStaged, lookup, lookupLegacy, pasteFromClipboard,
    lookingUp, checkingV6, error, setError, match, evidence, leak,
  };
}
