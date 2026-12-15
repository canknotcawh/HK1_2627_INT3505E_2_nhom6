import { expect, test, type APIRequestContext, type Page } from '@playwright/test';
import path from 'node:path';
import { adminUrl, api, bearer, json, loginForm, session, type User } from './support';

interface ManagedAdmin extends User {
  status: 'ACTIVE' | 'SUSPENDED';
  promotedBy: string | null;
  rootAdmin: boolean;
  canManage: boolean;
}

const password = process.env.E2E_ADMIN_PASSWORD ?? 'Playwright!12345';
const ROOT2_EMAIL = process.env.E2E_ROOT2_EMAIL ?? 'e2e-root-peer@example.test';
const CHILD_EMAIL = process.env.E2E_CHILD_EMAIL ?? 'e2e-child@example.test';
const GRANDCHILD_EMAIL = process.env.E2E_GRANDCHILD_EMAIL ?? 'e2e-grandchild@example.test';
const BRANCH_B_EMAIL = process.env.E2E_BRANCH_B_EMAIL ?? 'e2e-branch-b@example.test';
const EVIDENCE_DIR = process.env.E2E_EVIDENCE_DIR ?? path.join(process.cwd(), 'test-results', 'admin-hierarchy-evidence');

async function loginEmailUi(page: Page, email: string) {
  await page.goto(adminUrl() + '/admin/login');
  await page.getByPlaceholder('Email', { exact: true }).fill(email);
  await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
  await expect(page).toHaveURL(/\/admin\/dashboard$/);
}

async function loginApi(request: APIRequestContext, email: string) {
  return json<{ accessToken: string; user: User }>(
    await request.post(api('/public/auth/login'), { data: { email, password } }),
  );
}

async function findByEmail(request: APIRequestContext, token: string, email: string) {
  const page = await json<{ content: ManagedAdmin[] }>(
    await request.get(api('/admin/users'), {
      headers: { Authorization: 'Bearer ' + token },
      params: { q: email },
    }),
  );
  const found = page.content.find(item => item.email === email);
  expect(found, `Missing user ${email}`).toBeDefined();
  return found!;
}

async function capture(page: Page, filename: string) {
  await page.screenshot({ path: path.join(EVIDENCE_DIR, filename), fullPage: true });
}

test.describe('Phân cấp quản trị Cha-Con trên admin-web', () => {
  test('UI phân cấp admin: khóa thao tác với root/nhánh khác, cho phép cấp dưới và re-parent khi hạ quyền', { tag: '@admin-web' }, async ({ page, request, browser }) => {
    const root1 = await session(request, 'ADMIN');
    const root2 = await loginApi(request, ROOT2_EMAIL);

    const child = await findByEmail(request, root1.accessToken, CHILD_EMAIL);
    const grandchild = await findByEmail(request, root1.accessToken, GRANDCHILD_EMAIL);
    const branchB = await findByEmail(request, root2.accessToken, BRANCH_B_EMAIL);

    try {
      // Seed nhánh B để đối chiếu cross-branch: Root2 -> BranchB
      await expect(
        await request.patch(api(`/admin/users/${branchB.id}`), {
          headers: { Authorization: 'Bearer ' + root2.accessToken },
          data: { role: 'ADMIN' },
        }),
      ).toBeOK();

      // 1. Root1 đăng nhập, mở danh sách người dùng và kiểm tra menu của Root2 bị disable
      await page.goto(adminUrl() + '/admin/login');
      await loginForm(page, 'ADMIN');
      await expect(page).toHaveURL(/\/admin\/dashboard$/);

      await page.goto(adminUrl() + '/admin/users');
      const search = page.getByPlaceholder('Tìm theo tên hoặc email');
      await search.fill(ROOT2_EMAIL);
      const root2Row = page.getByRole('row').filter({ hasText: ROOT2_EMAIL });
      await expect(root2Row).toBeVisible();
      await root2Row.getByRole('button', { name: /Thao tác với người dùng/ }).click();
      await expect(page.getByRole('menuitem', { name: 'Tạm khóa' })).toBeDisabled();
      await expect(page.getByRole('menuitem', { name: 'Thu hồi vai trò' })).toBeDisabled();
      await capture(page, '01-root1-users-list-root2-disabled.png');

      // 2. Root1 mở chi tiết Root2 -> hiển thị "Admin gốc" & lý do khóa nút
      await page.goto(adminUrl() + `/admin/users/${root2.user.id}`);
      await expect(page.getByText('Admin gốc', { exact: true })).toBeVisible();
      await expect(page.getByText('Admin gốc không thể bị thay đổi qua ứng dụng.', { exact: true })).toBeVisible();
      await expect(page.getByRole('button', { name: 'Tạm khóa', exact: true })).toBeDisabled();
      await expect(page.getByRole('button', { name: 'Thu hồi vai trò', exact: true })).toBeDisabled();
      await capture(page, '02-root1-detail-root2-immune.png');

      // 3. Root1 cấp quyền admin cho Child trên UI -> hiển thị "Được cấp quyền bởi <root1.id>" & nút bật
      await page.goto(adminUrl() + `/admin/users/${child.id}`);
      page.once('dialog', d => d.accept());
      const promoteChildDone = page.waitForResponse(res =>
        res.request().method() === 'PATCH' && new URL(res.url()).pathname.endsWith(`/admin/users/${child.id}`),
      );
      await page.getByRole('button', { name: 'Cấp quyền admin', exact: true }).click();
      expect((await promoteChildDone).ok()).toBeTruthy();
      await expect(page.getByText(`Được cấp quyền bởi ${root1.user.id}`)).toBeVisible();
      await expect(page.getByRole('button', { name: 'Thu hồi vai trò', exact: true })).toBeEnabled();
      await capture(page, '03-root1-promoted-child-detail.png');

      // 4. Child đăng nhập ở trình duyệt riêng, cấp quyền cho Grandchild và kiểm tra quyền trên Root1 & BranchB
      const childPage = await browser.newPage({ viewport: { width: 1280, height: 800 } });
      try {
        await loginEmailUi(childPage, CHILD_EMAIL);

        // Child cấp quyền cho Grandchild
        await childPage.goto(adminUrl() + `/admin/users/${grandchild.id}`);
        childPage.once('dialog', d => d.accept());
        const promoteGrandDone = childPage.waitForResponse(res =>
          res.request().method() === 'PATCH' && new URL(res.url()).pathname.endsWith(`/admin/users/${grandchild.id}`),
        );
        await childPage.getByRole('button', { name: 'Cấp quyền admin', exact: true }).click();
        expect((await promoteGrandDone).ok()).toBeTruthy();
        await expect(childPage.getByText(`Được cấp quyền bởi ${child.id}`)).toBeVisible();
        await expect(childPage.getByRole('button', { name: 'Tạm khóa', exact: true })).toBeEnabled();
        await expect(childPage.getByRole('button', { name: 'Thu hồi vai trò', exact: true })).toBeEnabled();
        await capture(childPage, '04-child-promoted-grandchild-detail.png');

        // Child xem chi tiết nhánh khác (BranchB) -> bị chặn nút
        await childPage.goto(adminUrl() + `/admin/users/${branchB.id}`);
        await expect(childPage.getByText('Chỉ quản trị viên cấp trên đã cấp quyền mới có thể thao tác.', { exact: true })).toBeVisible();
        await expect(childPage.getByRole('button', { name: 'Tạm khóa', exact: true })).toBeDisabled();
        await expect(childPage.getByRole('button', { name: 'Thu hồi vai trò', exact: true })).toBeDisabled();
        await capture(childPage, '05-child-blocked-on-branch-b.png');

        // Child xem chi tiết Root1 -> bị chặn vì Root1 là admin gốc
        await childPage.goto(adminUrl() + `/admin/users/${root1.user.id}`);
        await expect(childPage.getByText('Admin gốc không thể bị thay đổi qua ứng dụng.', { exact: true })).toBeVisible();
        await expect(childPage.getByRole('button', { name: 'Thu hồi vai trò', exact: true })).toBeDisabled();
        await capture(childPage, '06-child-blocked-on-root1.png');
      } finally {
        await childPage.close();
      }

      // 5. Root1 hạ quyền Child (admin trung gian) trên UI, rồi kiểm tra Grandchild đã được re-parent sang Root1
      await page.goto(adminUrl() + `/admin/users/${child.id}`);
      page.once('dialog', d => d.accept());
      const demoteChildDone = page.waitForResponse(res =>
        res.request().method() === 'PATCH' && new URL(res.url()).pathname.endsWith(`/admin/users/${child.id}`),
      );
      await page.getByRole('button', { name: 'Thu hồi vai trò', exact: true }).click();
      expect((await demoteChildDone).ok()).toBeTruthy();
      await expect(page.getByText('Người dùng', { exact: true })).toBeVisible();

      await page.goto(adminUrl() + `/admin/users/${grandchild.id}`);
      await expect(page.getByText(`Được cấp quyền bởi ${root1.user.id}`)).toBeVisible();
      await expect(page.getByRole('button', { name: 'Thu hồi vai trò', exact: true })).toBeEnabled();
      await capture(page, '07-grandchild-reparented-to-root1.png');
    } finally {
      await request.patch(api(`/admin/users/${grandchild.id}`), { ...bearer(root1), data: { role: 'USER' } });
      await request.patch(api(`/admin/users/${child.id}`), { ...bearer(root1), data: { role: 'USER' } });
      await request.patch(api(`/admin/users/${branchB.id}`), {
        headers: { Authorization: 'Bearer ' + root2.accessToken },
        data: { role: 'USER' },
      });
    }
  });
});
