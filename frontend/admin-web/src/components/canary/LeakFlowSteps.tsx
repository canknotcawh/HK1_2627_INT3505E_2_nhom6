import { Check } from "lucide-react";

const steps = [
  { title: "Tải ảnh hoặc tra mã CNR", hint: "Tải ảnh rò lên hoặc nhập mã CNR in trên ảnh để biết ảnh thuộc sách nào." },
  { title: "Xem kết quả truy vết", hint: "Kiểm tra sách, trang và phiên đọc tìm được, rồi mở trang xếp hạng nghi vấn." },
  { title: "Xếp hạng nghi vấn", hint: "Chạy xếp hạng, xem người nào có bằng chứng mạnh nhất và đọc nhận định của AI." },
  { title: "Xử lý", hint: "Bấm vào người nghi vấn trong danh sách để mở hồ sơ hành vi, hoặc thu hồi token đang hoạt động của họ." },
] as const;

/**
 * Thanh bước của luồng điều tra rò rỉ: bước đã xong có dấu tích, bước hiện tại tô màu chủ đạo kèm dòng
 * "việc cần làm bây giờ", các bước sau để mờ. current đếm từ 1.
 */
export function LeakFlowSteps({ current }: { current: 1 | 2 | 3 | 4 }) {
  return (
    <nav aria-label="Các bước điều tra rò rỉ" className="rounded-xl border border-border bg-card p-4">
      <ol className="grid gap-3 sm:grid-cols-4">
        {steps.map((step, index) => {
          const number = index + 1;
          const done = number < current;
          const active = number === current;
          return (
            <li key={step.title} aria-current={active ? "step" : undefined} className="flex items-center gap-2.5">
              <span
                className={`flex size-7 shrink-0 items-center justify-center rounded-full text-sm font-semibold ${
                  done ? "bg-primary/15 text-primary" : active ? "bg-primary text-primary-foreground" : "bg-muted text-muted-foreground"
                }`}
              >
                {done ? <Check className="size-4" aria-hidden="true" /> : number}
              </span>
              <span className={`text-sm leading-snug ${active ? "font-semibold text-foreground" : done ? "text-foreground" : "text-muted-foreground"}`}>
                {step.title}
              </span>
            </li>
          );
        })}
      </ol>
      <p className="mt-3 rounded-lg bg-primary/10 px-3 py-2 text-sm text-foreground">
        <span className="font-semibold text-primary">Việc cần làm bây giờ: </span>
        {steps[current - 1].hint}
      </p>
    </nav>
  );
}
