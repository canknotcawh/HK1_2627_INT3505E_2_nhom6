import { browser } from 'k6/browser';
import { Counter, Trend } from 'k6/metrics';
import { accounts, adminWeb, readerWeb, stats } from './staging-common.js';

const mode = __ENV.STAGING_PAGE_MODE || 'landing';
if (!['landing', 'dashboard'].includes(mode)) throw new Error('Choose landing or dashboard');
const ready = new Trend(`${mode}_ready_ms`, true);
const completed = new Counter('staging_page_runs');

export const options = {
  scenarios: {
    page: { executor: 'shared-iterations', vus: 1, iterations: 3, maxDuration: '4m',
      options: { browser: { type: 'chromium' } } },
  },
  thresholds: { staging_page_runs: ['count>=3'] },
  summaryTrendStats: stats,
};

export default async function () {
  const page = await browser.newPage();
  try {
    if (mode === 'dashboard') {
      const admin = accounts().ADMIN;
      if (!admin?.email || !admin?.password) throw new Error('Missing staging admin fixture');
      await page.goto(adminWeb + '/admin/login', { waitUntil: 'domcontentloaded' });
      await page.locator('input[type=email]').fill(admin.email);
      await page.locator('input[type=password]').fill(admin.password);
      await Promise.all([
        page.waitForURL(adminWeb + '/admin/dashboard', { waitUntil: 'domcontentloaded' }),
        page.locator('form button[type=submit]').click(),
      ]);
      const card = page.getByText('Tổng người dùng', { exact: true });
      await card.waitFor({ state: 'visible' });
      const start = Date.now();
      await page.reload({ waitUntil: 'domcontentloaded' });
      await card.waitFor({ state: 'visible' });
      ready.add(Date.now() - start);
    } else {
      const start = Date.now();
      await page.goto(readerWeb, { waitUntil: 'domcontentloaded' });
      await page.getByRole('textbox', { name: 'Tìm sách', exact: true }).waitFor({ state: 'visible' });
      ready.add(Date.now() - start);
    }
    completed.add(1);
  } finally {
    await page.close();
  }
}
