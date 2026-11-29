import { useCallback, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";
import { Link } from "react-router-dom";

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
type Mode = "identify" | "align" | "preprocess" | "vote";
type FilterResults = Partial<Record<Filter, Blob | string>>;
type DecodeResult =
  | { status: "matched"; fingerprint: string; confidencePercent: number; authenticatedBlocks: number;
      logUrl: string; evidenceMethod?: "dwt_reference" }
  | { status: "insufficient_evidence"; validBlocks: number };

const actionLabels: Record<Exclude<Mode, "vote">, string> = {
  identify: "Tìm trang",
  align: "Căn chỉnh ảnh",
  preprocess: "Chuẩn bị tiền xử lý",
};

const automaticFilters = filters.filter(({ id }) => id !== "esdnet");
const voteSteps = [
  "Đang đọc và đối chiếu dấu QR…",
  "Đang nhận dạng và căn chỉnh ảnh…",
  ...automaticFilters.map(({ label }) => `Đang tiền xử lý · ${label}`),
  "Đang bỏ phiếu và xác minh mã phiên…",
];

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

async function decodeImages(match: Match, input: Blob, results: FilterResults) {
  const images = new FormData();
  images.append("raw", input, "aligned.png");
  for (const { id } of filters) {
    const result = results[id];
    if (result instanceof Blob) images.append(id, result, `${id}.png`);
  }
  const { data } = await apiClient.post<DecodeResult>(
    `/admin/page-matching/decode/${match.documentId}/${match.pageNumber}`, images, { timeout: 120_000 },
  );
  return data;
}

function DecodeOutcome({ result, qr = false }: { result: DecodeResult; qr?: boolean }) {
  if (result.status === "insufficient_evidence") return <p role="status" className="text-sm">Không đủ căn cứ</p>;
  const evidenceLabel = qr ? "dấu QR đối chiếu"
    : result.evidenceMethod === "dwt_reference" ? "block đối chiếu DWT" : "block xác thực";
  return (
    <div role="status" className="space-y-1 text-sm">
      <p>Mã phiên <strong className="font-mono">{result.fingerprint}</strong></p>
      <p>Độ tin cậy {result.confidencePercent.toFixed(1)}% · {result.authenticatedBlocks} {evidenceLabel}</p>
      <Link className="font-medium text-[#c7001e] underline" to={result.logUrl}>Mở phiên trong Nhật ký</Link>
    </div>
  );
}

function RedProgress({ label, completed, total, active = true }: {
  label: string; completed?: number; total?: number; active?: boolean;
}) {
  const percent = completed !== undefined && total ? (completed / total) * 100 : undefined;
  return (
    <div className="space-y-2">
      <div className="flex items-center justify-between gap-3 text-sm text-gray-700">
        <span role="status" className="flex items-center gap-2">
          {active && <span aria-hidden="true" data-loading="true"
            className="size-4 shrink-0 rounded-full border-2 border-red-200 border-t-[#e60023] motion-safe:animate-spin" />}
          {label}
        </span>
        {percent !== undefined && <span className="tabular-nums">{Math.round(percent)}%</span>}
      </div>
      <div role="progressbar" aria-label={label} aria-valuenow={percent === undefined ? undefined : Math.round(percent)}
        className="h-2 w-full overflow-hidden rounded-full bg-red-100">
        <div className={`h-full rounded-full bg-[#e60023] motion-safe:transition-[width] ${active ? "motion-safe:animate-pulse" : ""}`}
          style={{ width: percent === undefined ? "100%" : `${percent}%` }} />
      </div>
    </div>
  );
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
  const [processed, setProcessed] = useState(0);
  const [results, setResults] = useState<FilterResults>({});
  const [readError, setReadError] = useState(false);
  const [decoding, setDecoding] = useState(false);
  const [decoded, setDecoded] = useState<DecodeResult>();
  const [decodeError, setDecodeError] = useState("");

  async function run(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (busy || decoding || selected.length === 0) return;
    setBusy(true);
    setProcessed(0);
    setResults({});
    setReadError(false);
    setDecoded(undefined);
    setDecodeError("");
    try {
      const input = await readAlignedPng(alignedPng);
      for (const method of selected) {
        const result = await runFilter(match, method, input);
        setResults((previous) => ({ ...previous, [method]: result }));
        setProcessed((count) => count + 1);
      }
    } catch {
      setReadError(true);
    } finally {
      setBusy(false);
    }
  }

  async function decode() {
    if (busy || decoding) return;
    setDecoding(true);
    setDecoded(undefined);
    setDecodeError("");
    try {
      const input = await readAlignedPng(alignedPng);
      setDecoded(await decodeImages(match, input, results));
    } catch (error) {
      const tooLarge = isAxiosError(error) && error.response?.status === 413;
      setDecodeError(tooLarge
        ? "Các ảnh vượt giới hạn tải lên. Hãy chạy lại với ít bộ lọc hơn."
        : "Không thể hoàn tất giải mã DWT.");
    } finally {
      setDecoding(false);
    }
  }

  return (
    <section className="space-y-4">
      <form onSubmit={run} className="space-y-3 rounded-xl border border-gray-200 bg-white p-5">
        <fieldset disabled={busy || decoding}>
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
        <button type="submit" disabled={busy || decoding || selected.length === 0}
          className="rounded-md bg-[#e60023] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
          Chạy bộ lọc đã chọn
        </button>
        {busy && <RedProgress label="Tiến độ tiền xử lý ảnh" completed={processed} total={selected.length} />}
        {readError && <p role="status" className="text-sm">Không đọc được ảnh đã căn chỉnh.</p>}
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
      <section className="space-y-2 rounded-xl border border-gray-200 bg-white p-5">
        <h3 className="font-semibold">Giải mã DWT</h3>
        <p className="text-sm text-gray-600">Dùng ảnh đã căn chỉnh và các phiên bản lọc thành công đang hiển thị.</p>
        <button type="button" disabled={busy || decoding} onClick={() => void decode()}
          className="rounded-md bg-[#e60023] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
          Giải mã mã phiên
        </button>
        {decoding && <RedProgress label="Đang bỏ phiếu và xác minh mã phiên" />}
        {decodeError && <p role="alert" className="text-sm text-red-700">{decodeError}</p>}
        {decoded && <DecodeOutcome result={decoded} />}
      </section>
    </section>
  );
}

export default function DevPage() {
  const [file, setFile] = useState<File>();
  const [page, setPage] = useState<{ match: Match; image: Blob }>();
  const [message, setMessage] = useState("");
  const [pending, setPending] = useState(false);
  const [voteProgress, setVoteProgress] = useState(0);
  const [mode, setMode] = useState<Mode>("identify");
  const [voted, setVoted] = useState<{ result: DecodeResult; branches?: number }>();

  async function processFile(imageFile: File, selectedMode: Mode) {
    if (pending) return;
    setMessage("");
    setPage(undefined);
    setVoted(undefined);
    if (!["image/png", "image/jpeg"].includes(imageFile.type) || imageFile.size > 10 * 1024 * 1024) {
      setMessage("Chọn ảnh JPEG hoặc PNG có dung lượng tối đa 10 MiB.");
      return;
    }
    setPending(true);
    setVoteProgress(0);
    if (selectedMode !== "vote") {
      setMessage(selectedMode === "identify" ? "Đang nhận dạng và xác minh trang…" : "Đang nhận dạng và căn chỉnh ảnh…");
    }
    let voting = false;
    try {
      if (selectedMode === "vote") {
        const { data: qr } = await apiClient.post<DecodeResult>(
          "/admin/page-matching/decode-qr", imageFile,
          { headers: { "Content-Type": imageFile.type }, timeout: 15_000 },
        ).catch(() => ({ data: undefined }));
        if (qr?.status === "matched") {
          setVoteProgress(voteSteps.length);
          setVoted({ result: qr });
          return;
        }
        setVoteProgress(1);
      }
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
        if (selectedMode === "vote" && data.alignment) {
          voting = true;
          setVoteProgress(2);
          const input = await readAlignedPng(data.alignment.alignedImagePng);
          const results: FilterResults = {};
          let branches = 0;
          for (const [index, { id }] of automaticFilters.entries()) {
            const output = await runFilter(data, id, input);
            results[id] = output;
            if (output instanceof Blob) branches++;
            setVoteProgress(index + 3);
          }
          if (branches === 0) {
            setMessage("Không tạo được nhánh tiền xử lý. Hãy thử lại ảnh.");
            return;
          }
          setVoted({ result: await decodeImages(data, input, results), branches });
          setVoteProgress(voteSteps.length);
        }
        setMessage("");
      } else {
        setMessage(messages[data.status]);
      }
    } catch (error) {
      const tooLarge = isAxiosError(error) && error.response?.status === 413;
      setMessage(voting
        ? tooLarge ? "Các nhánh vượt giới hạn tải lên. Có thể thử ít nhánh hơn trong chế độ Tiền xử lý ảnh."
          : "Không thể hoàn tất bỏ phiếu DWT."
        : errorMessage(error));
    } finally {
      setPending(false);
    }
  }

  const alignment = page?.match.alignment;

  return (
    <section className="space-y-5">
      <form onSubmit={(event) => {
        event.preventDefault();
        if (file && mode !== "vote") void processFile(file, mode);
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
              setVoted(undefined);
              if (next === "vote" && file) void processFile(file, next);
            }}
            className="rounded-md border border-gray-200 bg-white px-2 py-1.5"
          >
            <option value="identify">Tìm trang</option>
            <option value="align">Căn chỉnh ảnh</option>
            <option value="preprocess">Tiền xử lý ảnh</option>
            <option value="vote">Bỏ phiếu</option>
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
              setVoted(undefined);
              if (chosen && mode === "vote") {
                event.currentTarget.value = "";
                void processFile(chosen, mode);
              }
            }}
            className="text-sm file:mr-3 file:rounded-md file:border-0 file:bg-gray-100 file:px-3 file:py-2"
          />
          {mode !== "vote" && <button type="submit" disabled={!file || pending}
            className="rounded-md bg-[#e60023] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
            {actionLabels[mode]}
          </button>}
          {mode === "vote" && file && <span className="break-all text-sm text-gray-600">{file.name}</span>}
        </div>
        {mode === "vote" && (pending || voted) && <RedProgress
          label={pending ? voteSteps[voteProgress] : "Đã hoàn tất bỏ phiếu"}
          completed={voteProgress} total={voteSteps.length} active={pending} />}
        {message && <p role="status" className="text-sm text-gray-700">{message}</p>}
      </form>
      {voted && (
        <section className="space-y-2 rounded-xl border border-gray-200 bg-white p-5">
          <h3 className="font-semibold">Kết quả bỏ phiếu</h3>
          <p className="text-sm text-gray-600">
            {voted.branches === undefined
              ? "Đã đối chiếu các dấu QR trên ảnh với nhật ký phát hành."
              : `Đã dùng ảnh căn chỉnh và ${voted.branches}/${automaticFilters.length} nhánh tiền xử lý.`}
          </p>
          <DecodeOutcome result={voted.result} qr={voted.branches === undefined} />
        </section>
      )}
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
