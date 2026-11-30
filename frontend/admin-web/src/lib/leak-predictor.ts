import axios from "axios";

export type RiskLevel = "LOW" | "MEDIUM" | "HIGH" | "CRITICAL";
export type RecommendedAction = "MONITOR" | "WARN" | "REVOKE_TOKENS" | "SUSPEND_USER";

export type AnalyzeLeakPayload = {
  from?: string;
  to?: string;
  book_id?: string | null;
  top_k?: number;
};

export type SuspectRankItem = {
  rank: number;
  user_id: string;
  email: string;
  full_name: string;
  user_status: string;
  deterministic_score: number;
  max_session_score: number;
  suspicious_session_count: number;
  risk_level: RiskLevel;
  confidence: number;
  breakdown: Record<string, number>;
  detected_combinations: string[];
  reasoning: string;
  recommended_action: RecommendedAction;
};

export type LeakAnalysisResponse = {
  window: {
    from: string;
    to: string;
    book_id: string | null;
  };
  total_candidates_evaluated: number;
  model: string;
  summary: string;
  ranked_suspects: SuspectRankItem[];
};

function resolveAiBaseUrl(): string {
  const raw = import.meta.env.VITE_AI_API_BASE_URL || `${window.location.protocol}//localhost:6767`;
  const parsed = new URL(raw, window.location.origin);
  if (
    ["localhost", "127.0.0.1"].includes(parsed.hostname)
    && !["localhost", "127.0.0.1"].includes(window.location.hostname)
  ) {
    parsed.hostname = window.location.hostname;
  }
  return parsed.toString().replace(/\/$/, "");
}

const aiClient = axios.create({
  baseURL: resolveAiBaseUrl(),
  timeout: 45_000,
});

export async function analyzeLeakPredictions(
  payload: AnalyzeLeakPayload,
): Promise<LeakAnalysisResponse> {
  const response = await aiClient.post<LeakAnalysisResponse>(
    "/api/v1/leak-predictions/analyze",
    payload,
  );
  return response.data;
}

export function formatAiError(error: unknown): string {
  if (axios.isAxiosError(error)) {
    const detail = (error.response?.data as { detail?: string } | undefined)?.detail;
    if (detail) {
      return detail;
    }
    if (!error.response) {
      return `Không kết nối được tới AI service (${resolveAiBaseUrl()}). Hãy chắc chắn đã chạy ai-leak-predictor ở cổng 6767.`;
    }
    return `AI service trả lỗi HTTP ${error.response.status}.`;
  }
  return error instanceof Error ? error.message : "Không thể chạy phân tích AI.";
}
