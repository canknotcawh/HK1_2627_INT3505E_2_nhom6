import { useEffect, useState } from "react";
import { Link } from "react-router-dom";
import apiClient from "../../lib/api-client";
import { actionErrorMessage } from "../../lib/http-errors";
import { LogTable } from "./LogTable";
import { LegacyTraceResult } from "./TraceResults";
import { logPath } from "./types";
import type { PreviewLog } from "./types";

/** Mở từ liên kết `?tokenId=`: các phiên preview của một canary token. */
export function TokenSessions({ tokenId }: { tokenId: string }) {
  const [sessions, setSessions] = useState<PreviewLog[]>();

  useEffect(() => {
    const request = new AbortController();
    apiClient.get<PreviewLog[]>(`/admin/canary-tokens/${tokenId}/preview-sessions`, { signal: request.signal })
      .then(({ data }) => { if (!request.signal.aborted) setSessions(data); })
      .catch(() => { if (!request.signal.aborted) setSessions([]); });
    return () => request.abort();
  }, [tokenId]);

  if (!sessions) return null;
  return (
    <section className="min-w-0 overflow-hidden rounded-xl border border-border bg-card" aria-labelledby="token-sessions-heading">
      <div className="p-4 sm:p-5">
        <h2 id="token-sessions-heading" className="font-semibold">Phiên preview của canary token</h2>
        <p className="mt-1 text-sm text-muted-foreground">
          <Link className="text-primary underline" to={`/admin/canary?tokenId=${tokenId}`}>Xem hồ sơ hành vi</Link>
        </p>
      </div>
      {sessions.length > 0 ? <LogTable logs={sessions} label="Phiên preview của canary token" />
        : <p className="border-t border-border p-5 text-sm text-muted-foreground">Token này chưa có phiên preview trong 30 ngày qua.</p>}
    </section>
  );
}

/** Mở từ liên kết `?fingerprint=`: tra thẳng một mã phiên 12 ký tự. */
export function LinkedFingerprint({ fingerprint }: { fingerprint: string }) {
  const valid = /^[0-9a-f]{12}$/i.test(fingerprint);
  const [log, setLog] = useState<PreviewLog>();
  const [error, setError] = useState("");

  useEffect(() => {
    if (!valid) return;
    const request = new AbortController();
    apiClient.get<PreviewLog>(`${logPath}/${encodeURIComponent(fingerprint)}`, { signal: request.signal })
      .then(({ data }) => {
        if (request.signal.aborted) return;
        setLog(data);
        setError("");
      }).catch(requestError => {
        if (!request.signal.aborted) setError(actionErrorMessage(requestError, "Tra cứu thất bại. Vui lòng thử lại."));
      });
    return () => request.abort();
  }, [valid, fingerprint]);

  if (error) return <p className="px-5 pb-4 text-sm text-destructive" role="alert">{error}</p>;
  return log ? <LegacyTraceResult log={log} /> : null;
}
