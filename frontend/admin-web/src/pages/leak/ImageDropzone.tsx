import { useRef, useState } from "react";
import { Search } from "lucide-react";
import { Button } from "../../components/ui/button";

/** Vùng nhận ảnh nghi vấn: kéo thả, chọn tệp, dán clipboard; có xem trước và nút tra cứu. */
export function ImageDropzone({ staged, stagedUrl, busy, onStage, onReject, onClear, onLookup, onPasteClipboard }: {
  staged: File | null;
  stagedUrl: string;
  busy: boolean;
  onStage: (file: File) => void;
  onReject: (message: string) => void;
  onClear: () => void;
  onLookup: (file: File) => void;
  onPasteClipboard: () => void;
}) {
  const fileInputRef = useRef<HTMLInputElement>(null);
  const [dragging, setDragging] = useState(false);

  return (
    <div className="grid min-w-0 gap-2">
      <span id="preview-image-label" className="text-sm font-medium">Ảnh tra cứu</span>
      <input ref={fileInputRef} aria-labelledby="preview-image-label" type="file"
        accept="image/*,.png,.jpg,.jpeg,.webp,.gif,.bmp,.avif" hidden
        onChange={event => {
          const selected = event.currentTarget.files?.[0];
          event.currentTarget.value = "";
          if (selected) onStage(selected);
        }} />
      <div
        onDragOver={event => { event.preventDefault(); setDragging(true); }}
        onDragLeave={() => setDragging(false)}
        onDrop={event => {
          event.preventDefault();
          setDragging(false);
          const dropped = Array.from(event.dataTransfer.files).find(item => item.type.startsWith("image/"));
          if (dropped) onStage(dropped);
          else onReject("Chỉ nhận tệp ảnh (PNG, JPG, WebP…).");
        }}
        className={`flex min-h-24 min-w-0 flex-col items-center justify-center gap-2 rounded-lg border border-dashed px-3 py-3 text-center text-sm ${
          dragging ? "border-primary bg-primary/5" : "border-input bg-background"}`}>
        <span className="text-muted-foreground">Kéo thả ảnh vào đây, dán bằng Ctrl+V, hoặc</span>
        <span className="flex flex-wrap items-center justify-center gap-2">
          <Button type="button" variant={staged ? "outline" : "default"} size="sm" disabled={busy} onClick={() => fileInputRef.current?.click()}>
            Chọn ảnh
          </Button>
          <Button type="button" variant="outline" size="sm" disabled={busy} onClick={onPasteClipboard}>
            Dán từ clipboard
          </Button>
        </span>
        {staged && stagedUrl && (
          <div className="grid w-full justify-items-center gap-2 border-t border-border pt-3">
            <img src={stagedUrl} alt="Ảnh sắp tra cứu" className="max-h-48 max-w-full rounded border border-border object-contain" />
            <span className="min-w-0 max-w-full truncate text-sm text-muted-foreground" title={staged.name}>{staged.name}</span>
            <span className="flex flex-wrap justify-center gap-2">
              <Button type="button" size="sm" disabled={busy} onClick={() => onLookup(staged)}>
                <Search aria-hidden="true" /> Tra cứu ảnh này
              </Button>
              <Button type="button" variant="outline" size="sm" disabled={busy} onClick={onClear}>Bỏ ảnh</Button>
            </span>
          </div>
        )}
      </div>
    </div>
  );
}
