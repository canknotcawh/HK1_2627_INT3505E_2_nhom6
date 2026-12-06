import { expect, test } from "@playwright/test";

const sidebar = (page: import("@playwright/test").Page) => page.getByRole("complementary", { name: "Điều hướng chính" });

test.describe("Landing page", () => {
  test("không có sidebar lẫn header, nút đăng nhập nằm ngay trên landing", async ({ page }) => {
    await page.goto("/");
    await expect(page.getByRole("banner")).toHaveCount(0);
    await expect(sidebar(page)).toHaveCount(0);
    await expect(page.getByRole("textbox", { name: "Tìm kiếm sách" })).toHaveCount(0);
    await expect(page.getByRole("textbox", { name: "Tìm sách" })).toBeVisible();
    await page.getByRole("button", { name: "Đăng nhập", exact: true }).click();
    await expect(page).toHaveURL(/\/login/);
  });

  test("các trang khác vẫn có sidebar", async ({ page }) => {
    await page.goto("/search");
    await expect(sidebar(page)).toBeVisible();
    await expect(sidebar(page).getByRole("link", { name: "Thể loại" })).toBeVisible();
    await expect(sidebar(page).getByRole("link", { name: "Báo cáo rò rỉ" })).toBeVisible();
  });

  test("tìm kiếm từ header chuyển sang trang kết quả", async ({ page }) => {
    await page.goto("/search");
    const box = page.getByRole("textbox", { name: "Tìm kiếm sách" });
    await box.fill("clean");
    await box.press("Enter");
    await expect(page).toHaveURL(/\/search\?q=clean/);
  });
});

test("bấm vùng trống của sidebar thì thu gọn/mở rộng, bấm liên kết thì không", async ({ page }) => {
  await page.goto("/search");
  const aside = page.getByRole("complementary", { name: "Điều hướng chính" });
  await expect(aside).toHaveCSS("width", "256px");
  await aside.click({ position: { x: 100, y: 500 } });
  await expect(aside).toHaveCSS("width", "68px");
  await aside.click({ position: { x: 30, y: 500 } });
  await expect(aside).toHaveCSS("width", "256px");
  await aside.getByRole("link", { name: "Thể loại" }).click();
  await expect(page).toHaveURL(/\/categories/);
  await expect(aside).toHaveCSS("width", "256px");
});
