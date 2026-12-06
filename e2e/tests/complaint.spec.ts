import { expect, test } from "@playwright/test";
import { createUser, makePng, signIn } from "./helpers";

const png = () => ({ name: "bang-chung.png", mimeType: "image/png", buffer: makePng() });

test.describe("Màn báo cáo rò rỉ", () => {
  test("bố cục: hai tab và bốn bước của form", async ({ page }) => {
    await page.goto("/complaint");
    await expect(page.getByRole("heading", { name: "Báo cáo rò rỉ nội dung sách" })).toBeVisible();
    await expect(page.getByRole("tab", { name: "Gửi báo cáo" })).toHaveAttribute("aria-selected", "true");
    await expect(page.getByRole("tab", { name: "Tra cứu kết quả" })).toBeVisible();
    for (const step of ["Bạn thấy điều gì?", "Ảnh bằng chứng", "Thông tin thêm", "Người gửi"]) {
      await expect(page.getByText(step, { exact: true })).toBeVisible();
    }
    await expect(page.getByRole("radio")).toHaveCount(4);
    await expect(page.getByRole("radio", { name: /Thấy nội dung sách trên website khác/ })).toBeChecked();
  });

  test("chọn lý do khác thì radio đổi theo", async ({ page }) => {
    await page.goto("/complaint");
    await page.getByRole("radio", { name: /Thấy bản sao đang được bán/ }).check();
    await expect(page.getByRole("radio", { name: /Thấy bản sao đang được bán/ })).toBeChecked();
    await expect(page.getByRole("radio", { name: /Thấy nội dung sách trên website khác/ })).not.toBeChecked();
  });

  test("chọn Lý do khác thì hiện ô mô tả bắt buộc ngay bên dưới", async ({ page }) => {
    await page.goto("/complaint");
    await expect(page.getByLabel("Mô tả lý do của bạn")).toHaveCount(0);
    await page.getByRole("radio", { name: /Lý do khác/ }).check();
    const box = page.getByLabel("Mô tả lý do của bạn");
    await expect(box).toBeVisible();
    await expect(box).toHaveAttribute("required", "");
    await expect(page.getByLabel("Ghi chú")).toHaveCount(0);
  });

  test("gửi thiếu ảnh bị chặn và báo lỗi", async ({ page }) => {
    await page.goto("/complaint");
    await page.getByLabel("Họ và tên").fill("Nguyen Van A");
    await page.getByLabel("Email", { exact: true }).fill("a@example.test");
    await page.getByRole("button", { name: "Gửi báo cáo" }).click();
    await expect(page.getByRole("alert")).toHaveText("Hãy đính kèm ảnh bằng chứng.");
  });

  test("từ chối tệp không phải ảnh", async ({ page }) => {
    await page.goto("/complaint");
    await page.getByLabel("Chọn ảnh bằng chứng").setInputFiles({ name: "ghi-chu.txt", mimeType: "text/plain", buffer: Buffer.from("xin chao") });
    await expect(page.getByRole("alert")).toHaveText("Chỉ nhận ảnh PNG, JPG hoặc WebP.");
  });

  test("khách gửi báo cáo rồi tra cứu bằng mã và email", async ({ page }) => {
    const email = `khach-${Date.now()}@example.test`;
    await page.goto("/complaint");
    await page.getByLabel("Chọn ảnh bằng chứng").setInputFiles(png());
    await expect(page.getByAltText("Ảnh bằng chứng đã chọn")).toBeVisible();
    await page.getByLabel("Họ và tên").fill("Khach E2E");
    await page.getByLabel("Email", { exact: true }).fill(email);
    await page.getByLabel("Ghi chú").fill("Thấy trang 22 trên một diễn đàn.");
    await page.getByRole("button", { name: "Gửi báo cáo" }).click();

    await expect(page.getByRole("heading", { name: "Đã nhận báo cáo của bạn" })).toBeVisible();
    const code = (await page.locator("span.font-mono").first().innerText()).trim();
    expect(code).toMatch(/^KN-[A-Z0-9]{8}$/);

    await page.getByRole("button", { name: "Tra cứu kết quả" }).click();
    await expect(page.getByLabel("Mã báo cáo")).toHaveValue(code);
    await page.getByRole("button", { name: "Tra cứu", exact: true }).click();
    await expect(page.getByText("Đang chờ quản trị viên xem xét")).toBeVisible();
  });

  test("tra cứu sai email báo không tìm thấy", async ({ page }) => {
    await page.goto("/complaint");
    await page.getByRole("tab", { name: "Tra cứu kết quả" }).click();
    await page.getByLabel("Mã báo cáo").fill("KN-ZZZZZZZZ");
    await page.getByLabel("Email", { exact: true }).fill("khong-co@example.test");
    await page.getByRole("button", { name: "Tra cứu", exact: true }).click();
    await expect(page.getByRole("alert")).toContainText("Không tìm thấy báo cáo");
  });

  test("độc giả đăng nhập: form điền sẵn, gửi xong thấy trong Báo cáo của tôi", async ({ page, request }) => {
    const user = await createUser(request);
    await signIn(page, user);
    await page.goto("/complaint");
    await expect(page.getByLabel("Email", { exact: true })).toHaveValue(user.email);
    await expect(page.getByLabel("Họ và tên")).toHaveValue(user.fullName);

    await page.getByRole("radio", { name: /chia sẻ trên mạng xã hội/ }).check();
    await page.getByLabel("Chọn ảnh bằng chứng").setInputFiles(png());
    await page.getByRole("button", { name: "Gửi báo cáo" }).click();
    await expect(page.getByRole("heading", { name: "Đã nhận báo cáo của bạn" })).toBeVisible();
    const code = (await page.locator("span.font-mono").first().innerText()).trim();

    await page.getByRole("button", { name: "Xem báo cáo của tôi" }).click();
    await expect(page.getByRole("heading", { name: /Báo cáo của tôi/ })).toBeVisible();
    await expect(page.getByText(code)).toBeVisible();
    await expect(page.getByText("Đang chờ", { exact: true }).first()).toBeVisible();
  });

  test("Gửi báo cáo khác quay lại form trống", async ({ page }) => {
    await page.goto("/complaint");
    await page.getByLabel("Chọn ảnh bằng chứng").setInputFiles(png());
    await page.getByLabel("Họ và tên").fill("Khach E2E");
    await page.getByLabel("Email", { exact: true }).fill(`khach2-${Date.now()}@example.test`);
    await page.getByRole("button", { name: "Gửi báo cáo" }).click();
    await page.getByRole("button", { name: "Gửi báo cáo khác" }).click();
    await expect(page.getByText("Ảnh bằng chứng", { exact: true })).toBeVisible();
    await expect(page.getByAltText("Ảnh bằng chứng đã chọn")).toHaveCount(0);
  });
});
