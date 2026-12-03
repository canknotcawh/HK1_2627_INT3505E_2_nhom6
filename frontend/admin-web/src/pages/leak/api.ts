import apiClient from "../../lib/api-client";
import { logPath } from "./types";
import type { Filters, PreviewLog } from "./types";

export function filterParams(page: number, filters: Filters) {
  const params: Record<string, string | number> = { page };
  if (filters.q.trim()) params.q = filters.q.trim();
  if (filters.from) params.from = new Date(`${filters.from}T00:00:00`).toISOString();
  if (filters.to) params.to = new Date(`${filters.to}T23:59:59`).toISOString();
  if (filters.canary) params.hasCanary = filters.canary;
  return params;
}

/** Giữ PNG (và JPEG nếu cho phép) nguyên bản; định dạng khác được vẽ lại thành PNG để tránh mất dấu. */
export async function prepareEvidence(file: Blob, allowJpeg = true): Promise<Blob> {
  if (file.type === "image/png" || (allowJpeg && file.type === "image/jpeg")) return file;

  const bitmap = await createImageBitmap(file);
  try {
    const canvas = document.createElement("canvas");
    canvas.width = bitmap.width;
    canvas.height = bitmap.height;
    const context = canvas.getContext("2d");
    if (!context) throw new Error("Canvas unavailable");
    context.drawImage(bitmap, 0, 0);
    const png = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, "image/png"));
    if (!png) throw new Error("PNG encoding failed");
    return png;
  } finally {
    bitmap.close();
  }
}

export async function lookupLegacyImage(image: Blob): Promise<PreviewLog> {
  const png = await prepareEvidence(image, false);
  const { data } = await apiClient.post<PreviewLog>(logPath + "/lookup-image", png, {
    headers: { "Content-Type": "image/png" },
  });
  return data;
}
