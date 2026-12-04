import { useState } from "react";
import type { FormEvent } from "react";
import { Search } from "lucide-react";
import { Link } from "react-router-dom";
import { Button } from "../../components/ui/button";
import apiClient from "../../lib/api-client";
import { actionErrorMessage } from "../../lib/http-errors";
import { SuspectRanking } from "./SuspectRanking";
import type { CanaryCodeToken } from "./types";

/**
 * Ảnh chụp bản đọc PDF đầy đủ hoặc Google Books không có QR/dấu ẩn, chỉ có mã CNR-xxxxxx in trên lớp phủ.
 * Nhập mã đọc được từ ảnh để tìm người đọc và mở dòng thời gian hành vi.
 */
export function CanaryCodeLookup() {
  const [code, setCode] = useState("");
  const [tokens, setTokens] = useState<CanaryCodeToken[]>();
  const [ranked, setRanked] = useState<CanaryCodeToken | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const search = async (event: FormEvent) => {
    event.preventDefault();
    if (code.trim().length < 6) {
      setError("Nhập ít nhất 6 ký tự của mã, ví dụ CNR-Gk28xh.");
      return;
    }
    setBusy(true);
    setError("");
    setRanked(null);
    try {
      const { data } = await apiClient.get<{ tokens: CanaryCodeToken[] }>("/admin/canary-tokens/lookup", {
        params: { value: code.trim() },
      });
      setTokens(data.tokens);
    } catch (requestError) {
      setTokens(undefined);
      setError(actionErrorMessage(requestError, "Không tra được mã canary"));
    } finally {
      setBusy(false);
    }
  };

  return (
    <section className="border-t border-border px-4 py-5 sm:px-5" aria-labelledby="canary-code-heading">
      <h2 id="canary-code-heading" className="text-base font-semibold">Tra mã CNR trên ảnh</h2>
      <p className="mt-1 text-sm text-muted-foreground">
        Dùng khi ảnh chụp từ bản đọc PDF hoặc Google Books: các bản này chỉ có mã <span className="font-mono">CNR-xxxxxx</span> in
        trên trang, không có QR hay dấu ẩn.
      </p>
      <form className="mt-3 flex flex-wrap gap-2" onSubmit={event => void search(event)}>
        <input value={code} onChange={event => setCode(event.target.value)} placeholder="CNR-xxxxxx"
          aria-label="Mã CNR trên ảnh" className="h-9 w-56 rounded-md border border-input bg-background px-3 font-mono text-sm" />
        <Button type="submit" variant="outline" size="sm" disabled={busy}><Search aria-hidden="true" /> Tra mã</Button>
      </form>
      {error && <p className="mt-2 text-sm text-destructive" role="alert">{error}</p>}
      {tokens && tokens.length === 0 && <p className="mt-2 text-sm text-muted-foreground">Không có token nào khớp mã này.</p>}
      {tokens && tokens.length > 0 && (
        <ul className="mt-3 grid gap-2">
          {tokens.map(token => (
            <li key={token.id} className="rounded-md border border-border p-3 text-sm">
              <div className="font-medium">{token.user.fullName} <span className="font-normal text-muted-foreground">({token.user.email})</span></div>
              <div className="text-muted-foreground">
                {token.book.title} · {token.purpose === "READ" ? "Đọc đầy đủ" : "Xem trước"} · {new Date(token.issuedAt).toLocaleString("vi-VN")}
              </div>
              <div className="mt-1 flex gap-3">
                <Link className="text-primary underline" to={`/admin/canary?tokenId=${token.id}`}>Hồ sơ hành vi</Link>
                <Link className="text-primary underline" to={`/admin/logs?tokenId=${token.id}`}>Phiên preview</Link>
                <button type="button" className="text-primary underline" aria-pressed={ranked?.id === token.id}
                  onClick={() => setRanked(token)}>
                  Xếp hạng nghi vấn
                </button>
              </div>
            </li>
          ))}
        </ul>
      )}
      {ranked && tokens?.some(token => token.id === ranked.id) && (
        <div className="mt-3">
          <SuspectRanking bookId={ranked.book.id} bookTitle={ranked.book.title} directMatchTokenId={ranked.id} sessionFound />
        </div>
      )}
    </section>
  );
}
