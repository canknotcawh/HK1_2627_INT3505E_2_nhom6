import { expect, test } from "@playwright/test";

const sidebar = (page: import("@playwright/test").Page) => page.getByRole("complementary", { name: "Điều hướng chính" });

test.describe("Landing page", () => {
  test("không hiện sidebar, vẫn có ô tìm kiếm và nút đăng nhập", async ({ page }) => {
    await page.goto("/");
    await expect(page.getByRole("textbox", { name: "Tìm kiếm sách" })).toBeVisible();
    await expect(page.getByRole("button", { name: "Đăng nhập", exact: true })).toBeVisible();
    await expect(sidebar(page)).toHaveCount(0);
    await expect(page.getByRole("button", { name: "Mở menu" })).toHaveCount(0);
  });

  test("các trang khác vẫn có sidebar", async ({ page }) => {
    await page.goto("/search");
    await expect(sidebar(page)).toBeVisible();
    await expect(sidebar(page).getByRole("link", { name: "Thể loại" })).toBeVisible();
    await expect(sidebar(page).getByRole("link", { name: "Báo cáo rò rỉ" })).toBeVisible();
  });

  test("tìm kiếm từ header chuyển sang trang kết quả", async ({ page }) => {
    await page.goto("/");
    const box = page.getByRole("textbox", { name: "Tìm kiếm sách" });
    await box.fill("clean");
    await box.press("Enter");
    await expect(page).toHaveURL(/\/search\?q=clean/);
  });
});
