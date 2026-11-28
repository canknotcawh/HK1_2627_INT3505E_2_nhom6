import { useCallback, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";

import apiClient from "../lib/api-client";

type Match = {
  status: "matched";
  documentId: string;
  canonicalImageUrl: string;
  documentName: string;
  pageNumber: number;
  alignment?: {
    alignedImagePng: string;
    validMaskPng: string;
    rotationDegrees: number;
    scaleX: number;
    scaleY: number;
    validFraction: number;
  };
};

type Result = Match | { status: "empty_index" | "no_match" | "ambiguous" };

const messages = {
  empty_index: "Chưa có PDF nào được lập chỉ mục.",
  no_match: "Chưa đủ bằng chứng để xác định trang PDF gốc.",
  ambiguous: "Nhiều trang phù hợp với ảnh này. Chưa thể xác định một trang duy nhất.",
};

const filters = [
  { id: "notch", label: "Sọc màn hình · FFT Gaussian Notch" },
  { id: "color", label: "Lớp màu · Hiệu chỉnh theo trang gốc" },
  { id: "gamma", label: "Độ sáng · Gamma" },
  { id: "contrast", label: "Tương phản · Hiệu chỉnh tuyến tính" },
  { id: "wiener", label: "Mất nét · Wiener" },
  { id: "median", label: "Nhiễu xung · Median thích nghi" },
  { id: "deblock", label: "Nén JPEG · Deblock" },
  { id: "esdnet", label: "Moiré phức tạp · ESDNet (tùy chọn)" },
] as const;

type Filter = (typeof filters)[number]["id"];
type Mode = "identify" | "align" | "preprocess";
type FilterResults = Partial<Record<Filter, Blob | string>>;
const actionLabels: Record<Mode, string> = {
  identify: "Tìm trang",
  align: "Căn chỉnh ảnh",
  preprocess: "Chuẩn bị tiền xử lý",
};

function readAlignedPng(png: string) {
  return fetch(`data:image/png;base64,${png}`).then((response) => response.blob());
}

async function runFilter(match: Match, method: Filter, input: Blob): Promise<Blob | string> {
  try {
    const { data } = await apiClient.post<Blob>(
      `/admin/page-matching/preprocess/${method}/${match.documentId}/${match.pageNumber}`, input,
      { headers: { "Content-Type": "image/png" }, responseType: "blob", timeout: 120_000 },
    );
    return data;
  } catch (error) {
    const unavailable = isAxiosError(error) && error.response?.status === 503;
    if (method === "esdnet" && unavailable) return "Mô hình ESDNet chưa sẵn sàng hoặc worker đang bận.";
    return unavailable ? "Worker đang bận. Hãy thử lại." : "Không thể xử lý ảnh bằng bộ lọc này.";
  }
}

function ImagePreview({ blob, alt }: { blob: Blob; alt: string }) {
  const attach = useCallback((image: HTMLImageElement | null) => {
    if (!image) return;
    const url = URL.createObjectURL(blob);
    image.src = url;
    return () => URL.revokeObjectURL(url);
  }, [blob]);
  return <img ref={attach} alt={alt} className="max-h-[75vh] w-full object-contain" />;
}

function errorMessage(error: unknown) {
  const status = isAxiosError(error) ? error.response?.status : undefined;
  if (status === 413) return "Ảnh vượt quá giới hạn 10 MiB.";
  if (status === 415 || status === 422) return "Không đọc được ảnh JPEG hoặc PNG này.";
  if (status === 503) return "Dịch vụ nhận dạng đang bận hoặc chưa sẵn sàng.";
  if (status === 504) return "Quá thời gian nhận dạng trang.";
  return "Không thể hoàn tất nhận dạng trang.";
}

function Preprocessing({ match, alignedPng }: { match: Match; alignedPng: string }) {
  const [selected, setSelected] = useState<Filter[]>([]);
  const [busy, setBusy] = useState(false);
  const [results, setResults] = useState<FilterResults>({});
  const [readError, setReadError] = useState(false);
  async function run(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || selected.length === 0) return;
    setBusy(true);
    setResults({});
    setReadError(false);
    try {
      const input = await readAlignedPng(alignedPng);
      for (const method of selected) {
        const result = await runFilter(match, method, input);
        setResults((previous) => ({ ...previous, [method]: result }));
      }
    } catch {
      setReadError(true);
    } finally {
      setBusy(false);
    }
  }

  return (
    <section className="space-y-4">
      <form onSubmit={run} className="space-y-3 rounded-xl border border-gray-200 bg-white p-5">
        <fieldset disabled={busy}>
          <legend className="mb-2 text-base font-semibold">Tiền xử lý ảnh</legend>
          <p className="mb-3 text-sm text-gray-600">
            Chọn theo loại nhiễu. Mỗi bộ lọc tạo một ảnh riêng từ ảnh đã căn chỉnh.
          </p>
          <div className="grid gap-2 md:grid-cols-2">
            {filters.map(({ id, label }) => (
              <label key={id} className="flex items-center gap-2 text-sm">
                <input type="checkbox" checked={selected.includes(id)} onChange={(event) => {
                  const checked = event.currentTarget.checked;
                  setSelected((current) => checked ? [...current, id] : current.filter((method) => method !== id));
                }} />
                {label}
              </label>
            ))}
          </div>
        </fieldset>
        <button type="submit" disabled={busy || selected.length === 0}
          className="rounded-md bg-[#e60023] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
          Chạy bộ lọc đã chọn
        </button>
        {(busy || readError) && (
          <p role="status" className="text-sm">{busy ? "Đang xử lý các nhánh…" : "Không đọc được ảnh đã căn chỉnh."}</p>
        )}
      </form>
      <div className="grid gap-4 lg:grid-cols-2">
        {filters.map(({ id, label }) => {
          const result = results[id];
          return result && (
            <figure key={id} className="space-y-2 rounded-xl border border-gray-200 bg-gray-50 p-4">
              <figcaption className="text-sm font-semibold">{label}</figcaption>
              {typeof result === "string" ? <p role="alert" className="text-sm">{result}</p>
                : <ImagePreview blob={result} alt={label} />}
            </figure>
          );
        })}
      </div>
    </section>
  );
}

export default function DevPage() {
  const [file, setFile] = useState<File>();
  const [page, setPage] = useState<{ match: Match; image: Blob }>();
  const [message, setMessage] = useState("");
  const [pending, setPending] = useState(false);
  const [mode, setMode] = useState<Mode>("identify");

  async function processFile(imageFile: File, selectedMode: Mode) {
    if (pending) return;
    setMessage("");
    setPage(undefined);
    if (!["image/png", "image/jpeg"].includes(imageFile.type) || imageFile.size > 10 * 1024 * 1024) {
      setMessage("Chọn ảnh JPEG hoặc PNG có dung lượng tối đa 10 MiB.");
      return;
    }
    setPending(true);
    try {
      const endpoint = selectedMode === "identify" ? "identify" : "align";
      const { data } = await apiClient.post<Result>(`/admin/page-matching/${endpoint}`, imageFile, {
        headers: { "Content-Type": imageFile.type },
        timeout: 120_000,
      });
      if (data.status === "matched") {
        const image = await apiClient.get<Blob>(data.canonicalImageUrl, { responseType: "blob" });
        setPage({ match: data, image: image.data });
        if (selectedMode !== "identify" && !data.alignment) {
          setMessage("Đã tìm được trang gốc. Chưa đủ điểm khớp SIFT để căn chỉnh ảnh.");
          return;
        }
        setMessage("");
      } else {
        setMessage(messages[data.status]);
      }
    } catch (error) {
      setMessage(errorMessage(error));
    } finally {
      setPending(false);
    }
  }

  const alignment = page?.match.alignment;

  return (
    <section className="space-y-5">
      <form onSubmit={(event) => {
        event.preventDefault();
        if (file) void processFile(file, mode);
      }} className="space-y-3 rounded-xl border border-gray-200 bg-white p-5">
        <h2 className="text-lg font-semibold text-gray-900">Tìm trang PDF gốc</h2>
        <label className="flex flex-wrap items-center gap-2 text-sm font-medium">
          Chế độ
          <select
            value={mode}
            disabled={pending}
            onChange={(event) => {
              const next = event.currentTarget.value as Mode;
              setMode(next);
              setPage(undefined);
              setMessage("");
            }}
            className="rounded-md border border-gray-200 bg-white px-2 py-1.5"
          >
            <option value="identify">Tìm trang</option>
            <option value="align">Căn chỉnh ảnh</option>
            <option value="preprocess">Tiền xử lý ảnh</option>
          </select>
        </label>
        <label htmlFor="suspect-image" className="block text-sm font-medium">Ảnh nghi vấn</label>
        <div className="flex flex-wrap items-center gap-3">
          <input
            id="suspect-image"
            type="file"
            accept="image/jpeg,image/png"
            disabled={pending}
            onChange={(event) => {
              const chosen = event.currentTarget.files?.[0];
              setFile(chosen);
              setPage(undefined);
              setMessage("");
            }}
            className="text-sm file:mr-3 file:rounded-md file:border-0 file:bg-gray-100 file:px-3 file:py-2"
          />
          <button type="submit" disabled={!file || pending}
            className="rounded-md bg-[#e60023] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
            {actionLabels[mode]}
          </button>
        </div>
        <p role="status" className="text-sm text-gray-700">
          {pending ? (mode === "identify" ? "Đang nhận dạng và xác minh trang…" : "Đang nhận dạng và căn chỉnh ảnh…") : message}
        </p>
      </form>
      {file && (
        <div className="grid gap-4 lg:grid-cols-2">
          {!alignment && <figure className="space-y-3 rounded-xl border border-gray-200 bg-white p-4">
            <figcaption className="break-all text-sm font-semibold">Ảnh nghi vấn · {file.name}</figcaption>
            <ImagePreview blob={file} alt="Ảnh nghi vấn" />
          </figure>}
          {page && (
            <figure className="space-y-3 rounded-xl border border-gray-200 bg-white p-4">
              <figcaption className="text-sm font-semibold">
                {page.match.documentName} · Trang {page.match.pageNumber}
              </figcaption>
              <ImagePreview blob={page.image} alt={`Trang PDF gốc số ${page.match.pageNumber}`} />
            </figure>
          )}
          {alignment && (
            <figure className="space-y-3 rounded-xl border border-gray-200 bg-white p-4">
              <figcaption className="text-sm font-semibold">Ảnh nghi vấn sau căn chỉnh</figcaption>
              <img
                src={`data:image/png;base64,${alignment.alignedImagePng}`}
                alt="Ảnh nghi vấn sau căn chỉnh"
                className="max-h-[75vh] w-full bg-gray-100 object-contain"
              />
              <p className="text-sm text-gray-700">
                Vùng hợp lệ {(alignment.validFraction * 100).toFixed(1)}%
                {" · "}Góc hiệu chỉnh {alignment.rotationDegrees.toFixed(1)}°
                {" · "}Tỷ lệ tại tâm {alignment.scaleX.toFixed(2)} × {alignment.scaleY.toFixed(2)}
              </p>
              <a href={`data:image/png;base64,${alignment.validMaskPng}`} download="valid-mask.png"
                className="text-sm font-medium text-[#c7001e] underline">
                Tải mặt nạ vùng hợp lệ
              </a>
            </figure>
          )}
        </div>
      )}
      {mode === "preprocess" && page && alignment
        && <Preprocessing match={page.match} alignedPng={alignment.alignedImagePng} />}
    </section>
  );
}
