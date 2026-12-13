import { defineConfig, devices } from '@playwright/test';
import { existsSync } from 'node:fs';
import { loadEnvFile } from 'node:process';

if (existsSync('.env')) loadEnvFile('.env');

const staging = process.env.E2E_STAGING === '1';

export default defineConfig({
  testDir: './tests',
  workers: 1,
  timeout: 60_000,
  reporter: [['list'], ['html', { open: 'never' }]],
  projects: [
    {
      name: 'chromium',
      testMatch: process.env.E2E_AI_COMPLAINT_BOOK_ID
        ? ['**/*.ui.spec.ts', '**/ai-complaint.live.spec.ts']
        : '**/*.ui.spec.ts',
      use: {
        ...devices['Desktop Chrome'],
        ...(process.env.E2E_BROWSER_CHANNEL ? { channel: process.env.E2E_BROWSER_CHANNEL } : {}),
        screenshot: staging ? 'off' : 'on',
        trace: staging ? 'off' : 'retain-on-failure',
      },
    },
    {
      name: 'api',
      testMatch: '**/*.api.spec.ts',
    },
  ],
});
