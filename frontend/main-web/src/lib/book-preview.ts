import { isAxiosError } from "axios";
import apiClient from "./api-client";

export type PdfPreviewSession = {
  token: string;
  pageCount: number;
  fingerprint: string;
  canaryCode?: string | null;
  watermarkText?: string | null;
  expiresAt: string;
  dwtLayout?: { blockSize: number; footerHeight: number } | null;
};

function previewPath(bookId: string): string {
  return `/api/v1/public/books/${bookId}/preview`;
}

export async function hasPdfPreview(bookId: string, signal: AbortSignal): Promise<boolean> {
  const { data } = await apiClient.get<{ hasPdf: boolean }>(`${previewPath(bookId)}/source`, { signal });
  return data.hasPdf;
}

export async function startPdfPreview(bookId: string, signal: AbortSignal): Promise<PdfPreviewSession | null> {
  try {
    const { data } = await apiClient.post<PdfPreviewSession>(`${previewPath(bookId)}/sessions`, undefined, { signal });
    return data;
  } catch (error) {
    if (isAxiosError<{ code: string }>(error) && error.response?.data?.code === "PREVIEW_UNAVAILABLE") {
      return null;
    }
    throw error;
  }
}

export async function fetchPdfPreviewPage(
  bookId: string, page: number, token: string, signal: AbortSignal,
): Promise<Blob> {
  const { data } = await apiClient.get<Blob>(`${previewPath(bookId)}/pages/${page}`, {
    headers: { "X-Preview-Token": token },
    responseType: "blob",
    signal,
  });
  return data;
}

export type PreviewSuspiciousReason = "right-click" | "save-shortcut" | "print-shortcut"
  | "screenshot-key" | "copy-shortcut" | "select-all-shortcut" | "copy";

export function reportPreviewEvent(bookId: string, token: string, event: "CLOSE" | "RELOAD" | "SUSPICIOUS",
  reason?: PreviewSuspiciousReason) {
  const url = apiClient.getUri({ url: previewPath(bookId) + "/events", params: { event, reason } });
  void fetch(url, {
    method: "POST",
    headers: { "Content-Type": "text/plain" },
    body: token,
    keepalive: true,
  }).catch(() => undefined);
}
