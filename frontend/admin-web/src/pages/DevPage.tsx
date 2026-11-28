import { useCallback, useState, type FormEvent } from "react";
import { isAxiosError } from "axios";

import apiClient from "../lib/api-client";

type Match = {
  status: "matched";
  canonicalImageUrl: string;
  documentName: string;
  pageNumber: number;
};

type Result = Match | { status: "empty_index" | "no_match" | "ambiguous" };

const messages = {
  empty_index: "Chưa có PDF nào được lập chỉ mục.",
  no_match: "Chưa đủ bằng chứng để xác định trang PDF gốc.",
  ambiguous: "Nhiều trang phù hợp với ảnh này. Chưa thể xác định một trang duy nhất.",
};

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

export default function DevPage() {
  const [file, setFile] = useState<File>();
  const [page, setPage] = useState<{ match: Match; image: Blob }>();
  const [message, setMessage] = useState("");
  const [pending, setPending] = useState(false);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!file || pending) return;
    setMessage("");
    setPage(undefined);
    if (!["image/png", "image/jpeg"].includes(file.type) || file.size > 10 * 1024 * 1024) {
      setMessage("Chọn ảnh JPEG hoặc PNG có dung lượng tối đa 10 MiB.");
      return;
    }
    setPending(true);
    try {
      const { data } = await apiClient.post<Result>("/admin/page-matching/identify", file, {
        headers: { "Content-Type": file.type },
        timeout: 120_000,
      });
      if (data.status === "matched") {
        const image = await apiClient.get<Blob>(data.canonicalImageUrl, { responseType: "blob" });
        setPage({ match: data, image: image.data });
      } else {
        setMessage(messages[data.status]);
      }
    } catch (error) {
      setMessage(errorMessage(error));
    } finally {
      setPending(false);
    }
  }

  return (
    <section className="space-y-5">
      <form onSubmit={submit} className="space-y-3 rounded-xl border border-gray-200 bg-white p-5">
        <h2 className="text-lg font-semibold text-gray-900">Tìm trang PDF gốc</h2>
        <label htmlFor="suspect-image" className="block text-sm font-medium">Ảnh nghi vấn</label>
        <div className="flex flex-wrap items-center gap-3">
          <input
            id="suspect-image"
            type="file"
            accept="image/jpeg,image/png"
            disabled={pending}
            onChange={(event) => {
              setFile(event.currentTarget.files?.[0]);
              setPage(undefined);
              setMessage("");
            }}
            className="text-sm file:mr-3 file:rounded-md file:border-0 file:bg-gray-100 file:px-3 file:py-2"
          />
          <button type="submit" disabled={!file || pending}
            className="rounded-md bg-[#e60023] px-4 py-2 text-sm font-medium text-white disabled:opacity-50">
            Tìm trang
          </button>
        </div>
        <p role="status" className="text-sm text-gray-700">
          {pending ? "Đang nhận dạng và xác minh trang…" : message}
        </p>
      </form>
      {file && (
        <div className="grid gap-4 lg:grid-cols-2">
          <figure className="space-y-3 rounded-xl border border-gray-200 bg-white p-4">
            <figcaption className="break-all text-sm font-semibold">Ảnh nghi vấn · {file.name}</figcaption>
            <ImagePreview blob={file} alt="Ảnh nghi vấn" />
          </figure>
          {page && (
            <figure className="space-y-3 rounded-xl border border-gray-200 bg-white p-4">
              <figcaption className="text-sm font-semibold">
                {page.match.documentName} · Trang {page.match.pageNumber}
              </figcaption>
              <ImagePreview blob={page.image} alt={`Trang PDF gốc số ${page.match.pageNumber}`} />
            </figure>
          )}
        </div>
      )}
    </section>
  );
}
