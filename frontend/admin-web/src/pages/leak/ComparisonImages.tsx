import { useEffect, useRef, useState } from "react";
import type { Box } from "./types";

const imageClass = "block max-h-[70vh] w-full rounded-lg border border-border bg-muted/30 object-contain object-top";

export function ComparisonImage({ image, label }: { image: Blob; label: string }) {
  const imageRef = useRef<HTMLImageElement>(null);

  useEffect(() => {
    const element = imageRef.current;
    if (!element) return;
    const url = URL.createObjectURL(image);
    element.src = url;
    return () => URL.revokeObjectURL(url);
  }, [image]);

  return <img ref={imageRef} alt={label} className={imageClass} />;
}

/** Vẽ ảnh lên canvas và khoanh một khung bao quanh các vùng đối chiếu; lỗi vẽ thì quay về ảnh thường. */
export function MarkedImage({ image, label, markers, orientation = "none" }: {
  image: Blob;
  label: string;
  markers: Box[];
  orientation?: "none" | "from-image";
}) {
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let cancelled = false;
    async function draw() {
      const bitmap = await createImageBitmap(image, { imageOrientation: orientation });
      try {
        const canvas = canvasRef.current;
        if (!canvas || cancelled) return;
        canvas.width = bitmap.width;
        canvas.height = bitmap.height;
        const context = canvas.getContext("2d");
        if (!context) throw new Error("Canvas unavailable");
        context.drawImage(bitmap, 0, 0);
        context.lineWidth = Math.max(2, canvas.width / 350);
        const inset = context.lineWidth / 2;
        if (markers.length > 0) {
          let left = canvas.width;
          let top = canvas.height;
          let right = 0;
          let bottom = 0;
          for (const marker of markers) {
            left = Math.min(left, marker.x);
            top = Math.min(top, marker.y);
            right = Math.max(right, marker.x + marker.width);
            bottom = Math.max(bottom, marker.y + marker.height);
          }
          context.strokeStyle = "#2563eb";
          context.strokeRect(left + inset, top + inset, right - left - 2 * inset, bottom - top - 2 * inset);
        }
      } finally {
        bitmap.close();
      }
    }
    void draw().catch(() => { if (!cancelled) setFailed(true); });
    return () => { cancelled = true; };
  }, [image, markers, orientation]);

  if (failed) return <ComparisonImage image={image} label={label} />;
  return <canvas ref={canvasRef} role="img" aria-label={`${label} có đánh dấu vùng đối chiếu`}
    className={`${imageClass} h-auto`} />;
}
