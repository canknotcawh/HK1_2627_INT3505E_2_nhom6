import apiClient from "./api-client";

export type LoanStatus = "ACTIVE" | "RETURNED" | "OVERDUE" | "LOST" | "PENDING_RETURN";

export type LoanDto = {
  id: string;
  bookId: string;
  bookTitle: string;
  userId: string;
  userEmail: string;
  userFullName: string;
  borrowedAt: string;
  dueAt: string;
  returnedAt: string | null;
  status: LoanStatus;
  renewedCount: number;
};

export type LoanAction = "return" | "reject-return" | "lost" | "recover";

/**
 * Thao tác của admin trên một khoản mượn. Nhận sách và tìm lại sách mất đều là chuyển sang RETURNED
 * (backend tự phân biệt theo trạng thái hiện tại); từ chối yêu cầu trả là xoá yêu cầu trả.
 */
export async function runLoanAction(loanId: string, action: LoanAction): Promise<LoanDto> {
  if (action === "reject-return") {
    const response = await apiClient.delete<LoanDto>(`/admin/loans/${loanId}/return-request`);
    return response.data;
  }
  const status: LoanStatus = action === "lost" ? "LOST" : "RETURNED";
  const response = await apiClient.patch<LoanDto>(`/admin/loans/${loanId}`, { status });
  return response.data;
}

export async function scanOverdueLoans(): Promise<number> {
  const response = await apiClient.post<{ updated: number }>("/admin/loans/overdue-scans");
  return response.data.updated;
}
