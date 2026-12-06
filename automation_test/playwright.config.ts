import { defineConfig, devices } from '@playwright/test';
import { existsSync } from 'node:fs';
import { loadEnvFile } from 'node:process';

if (existsSync('.env')) loadEnvFile('.env');

export default defineConfig({
  testDir: './tests',
  workers: 1,
  timeout: 60_000,
  reporter: [['list'], ['html', { open: 'never' }]],
  projects: [
    {
      name: 'chromium',
      testMatch: '**/*.ui.spec.ts',
      use: { ...devices['Desktop Chrome'], screenshot: 'on', trace: 'retain-on-failure' },
    },
    {
      name: 'api',
      testMatch: '**/*.api.spec.ts',
    },
  ],
});
