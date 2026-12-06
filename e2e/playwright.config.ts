import { defineConfig, devices } from "@playwright/test";

/**
 * Chay: cd e2e && npm test
 * Can he thong dang chay (.\run-all.ps1): main-web 5173, backend 8080, Mailpit 8025.
 * Dung Chrome co san tren may nen khong can tai them trinh duyet.
 */
export default defineConfig({
  testDir: "./tests",
  timeout: 45_000,
  expect: { timeout: 8_000 },
  fullyParallel: false,
  workers: 1,
  retries: 0,
  reporter: [["list"], ["html", { open: "never" }]],
  use: {
    baseURL: process.env.LMS_WEB ?? "http://localhost:5173",
    trace: "retain-on-failure",
    screenshot: "only-on-failure",
    locale: "vi-VN",
  },
  projects: [
    { name: "desktop", use: { ...devices["Desktop Chrome"], channel: "chrome", viewport: { width: 1280, height: 800 } } },
  ],
});
