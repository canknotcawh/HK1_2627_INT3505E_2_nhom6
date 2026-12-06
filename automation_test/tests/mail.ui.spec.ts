import { expect, test, type APIRequestContext } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { readerUrl } from './support';

const mailpit = process.env.E2E_MAILPIT_URL;

async function received(request: APIRequestContext, email: string, pattern: RegExp, previous?: string) {
  let value: string | undefined;
  await expect.poll(async () => {
    const response = await request.get(new URL('/view/latest.txt', mailpit).href, {
      params: { query: 'to:' + email },
    });
    value = response.ok() ? pattern.exec(await response.text())?.[1] : undefined;
    return Boolean(value && value !== previous);
  }, { timeout: 15_000, message: 'Mailpit phải nhận thư tương ứng cho tài khoản test' }).toBe(true);
  return value!;
}

test('main-web 1, 4, 5, 6, 10, 13, 53 | Vòng đời tài khoản qua giao diện và Mailpit', { tag: '@main-web' }, async ({ page, request }) => {
  test.skip(!mailpit, 'Cần E2E_MAILPIT_URL và cấu hình gửi SMTP thử nghiệm');
  test.setTimeout(120_000);
  const email = randomUUID() + '@example.test';
  const password = 'Lms!Aa9-' + randomUUID();
  const codePattern = /Mã xác minh của bạn là (\d{6})/;
  const login = async (candidate: string) => {
    await page.goto(readerUrl() + '/login');
    await page.getByPlaceholder('Email', { exact: true }).fill(email);
    await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(candidate);
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
  };
  const verify = async (code: string) => {
    for (const [index, digit] of [...code].entries()) {
      await page.getByLabel('Chữ số ' + (index + 1), { exact: true }).fill(digit);
    }
    await page.getByRole('button', { name: 'Xác minh email', exact: true }).click();
  };

  await test.step('TC-01 | Đăng ký và nhận OTP cho tài khoản mới', async () => {
    await page.goto(readerUrl());
    await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
    await page.getByRole('button', { name: 'Chưa có tài khoản? Đăng ký' }).click();
    await page.getByPlaceholder('Họ và tên', { exact: true }).fill('Playwright Mailpit');
    await page.getByPlaceholder('Email', { exact: true }).fill(email);
    await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(password);
    await page.getByRole('button', { name: 'Đăng ký', exact: true }).click();
    await expect(page.getByRole('heading', { name: 'Xác minh email của bạn' })).toBeVisible();
  });
  await test.step('TC-04, TC-05, TC-06 | Từ chối OTP sai, gửi lại và xác minh bằng mã mới', async () => {
    const firstCode = await received(request, email, codePattern);
    const wrongCode = firstCode === '000000' ? '111111' : '000000';
    await verify(wrongCode);
    await expect(page.getByRole('alert')).toBeVisible();
    const resend = page.getByRole('button', { name: 'Gửi lại email', exact: true });
    await expect(resend).toBeEnabled({ timeout: 70_000 });
    await resend.click();
    const nextCode = await received(request, email, codePattern, firstCode);
    await verify(nextCode);
    await expect(page.getByRole('heading', { name: 'Email đã được xác minh' })).toBeVisible();
    await login(password);
    await expect(page).toHaveURL(/\/dashboard$/);
    await page.goto(readerUrl() + '/profile');
    await expect(page.getByLabel('Họ và tên', { exact: true })).toHaveValue('Playwright Mailpit');
    await expect(page.getByText(email, { exact: true }).first()).toBeVisible();
    await page.getByRole('button', { name: 'Đăng xuất', exact: true }).click();
    await expect(page).toHaveURL(new URL('/', readerUrl()).href);
  });

  const updatedPassword = 'Updated!Aa9-' + randomUUID();
  await test.step('TC-10 | Đổi mật khẩu qua liên kết email', async () => {
    await page.goto(readerUrl() + '/login');
    await page.getByText('Quên mật khẩu?', { exact: true }).click();
    await page.getByPlaceholder('Email', { exact: true }).fill(email);
    await page.getByRole('button', { name: 'Gửi hướng dẫn' }).click();
    const token = await received(request, email, /reset-password\?token=([\w-]+)/);
    await page.goto(readerUrl() + '/reset-password?token=' + encodeURIComponent(token));
    await page.getByPlaceholder('Mật khẩu mới', { exact: true }).fill(updatedPassword);
    await page.getByRole('button', { name: 'Đổi mật khẩu', exact: true }).click();
    await expect(page.getByRole('status')).toBeVisible();
    await login(password);
    await expect(page.getByRole('alert')).toHaveText('Email hoặc mật khẩu không đúng.');
    await login(updatedPassword);
    await expect(page).toHaveURL(/\/dashboard$/);
  });

  await test.step('TC-13 | Đổi mật khẩu từ hồ sơ và đăng nhập lại', async () => {
    const newPassword = 'Profile!Aa9-' + randomUUID();
    await page.goto(readerUrl() + '/profile');
    await page.getByRole('tab', { name: 'Mật khẩu & bảo mật' }).click();
    await page.getByLabel('Mật khẩu hiện tại', { exact: true }).fill(updatedPassword);
    await page.getByLabel('Mật khẩu mới', { exact: true }).fill(newPassword);
    await page.getByRole('button', { name: 'Đổi mật khẩu', exact: true }).click();
    await expect(page).toHaveURL(/\/login$/);
    await login(updatedPassword);
    await expect(page.getByRole('alert')).toHaveText('Email hoặc mật khẩu không đúng.');
    await login(newPassword);
    await expect(page).toHaveURL(/\/profile$/);
    await expect(page.getByLabel('Họ và tên', { exact: true })).toHaveValue('Playwright Mailpit');
  });
});
