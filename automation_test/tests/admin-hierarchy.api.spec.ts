import { expect, test, type APIRequestContext } from '@playwright/test';
import { api, bearer, json, session, type User } from './support';

interface ManagedAdmin extends User {
  status: 'ACTIVE' | 'SUSPENDED';
  promotedBy: string | null;
  rootAdmin: boolean;
  canManage: boolean;
}

interface AdminSession {
  accessToken: string;
  refreshToken: string;
  user: User;
}

const password = process.env.E2E_ADMIN_PASSWORD ?? 'Playwright!12345';
const ROOT2_EMAIL = process.env.E2E_ROOT2_EMAIL ?? 'e2e-root-peer@example.test';
const CHILD_EMAIL = process.env.E2E_CHILD_EMAIL ?? 'e2e-child@example.test';
const GRANDCHILD_EMAIL = process.env.E2E_GRANDCHILD_EMAIL ?? 'e2e-grandchild@example.test';
const BRANCH_B_EMAIL = process.env.E2E_BRANCH_B_EMAIL ?? 'e2e-branch-b@example.test';

async function loginByEmail(request: APIRequestContext, email: string): Promise<AdminSession> {
  return json<AdminSession>(
    await request.post(api('/public/auth/login'), { data: { email, password } }),
  );
}

async function findByEmail(request: APIRequestContext, actor: AdminSession, email: string): Promise<ManagedAdmin> {
  const page = await json<{ content: ManagedAdmin[] }>(
    await request.get(api('/admin/users'), { ...bearer(actor), params: { q: email } }),
  );
  const found = page.content.find(item => item.email === email);
  expect(found, `Missing user ${email}`).toBeDefined();
  return found!;
}

async function patchUser(
  request: APIRequestContext,
  actor: AdminSession,
  userId: string,
  data: { role?: 'ADMIN' | 'USER'; status?: 'ACTIVE' | 'SUSPENDED' },
  expectedStatus = 200,
) {
  const response = await request.patch(api(`/admin/users/${userId}`), { ...bearer(actor), data });
  expect(response.status()).toBe(expectedStatus);
  return response.json() as Promise<ManagedAdmin & { code?: string; message?: string }>;
}

test('Phân cấp quản trị Cha-Con: miễn nhiễm root, kiểm tra tổ tiên, tạm khóa trung gian và re-parent khi hạ quyền', async ({ request }) => {
  const root1 = await session(request, 'ADMIN');
  const root2 = await loginByEmail(request, ROOT2_EMAIL);

  const childInfo = await findByEmail(request, root1, CHILD_EMAIL);
  const grandchildInfo = await findByEmail(request, root1, GRANDCHILD_EMAIL);
  const branchBInfo = await findByEmail(request, root2, BRANCH_B_EMAIL);

  try {
    // 1. Root vs Root immunity & canManage = false
    const root2SeenByRoot1 = await json<ManagedAdmin>(
      await request.get(api(`/admin/users/${root2.user.id}`), bearer(root1)),
    );
    expect(root2SeenByRoot1.rootAdmin).toBe(true);
    expect(root2SeenByRoot1.promotedBy).toBeNull();
    expect(root2SeenByRoot1.canManage).toBe(false);

    expect(await patchUser(request, root1, root2.user.id, { role: 'USER' }, 403)).toMatchObject({
      code: 'ADMIN_HIERARCHY_FORBIDDEN',
    });
    expect(await patchUser(request, root1, root2.user.id, { status: 'SUSPENDED' }, 403)).toMatchObject({
      code: 'ADMIN_HIERARCHY_FORBIDDEN',
    });

    // 2. Build tree: Root1 -> Child -> Grandchild; Root2 -> BranchB
    const childPromoted = await patchUser(request, root1, childInfo.id, { role: 'ADMIN' }, 200);
    expect(childPromoted.promotedBy).toBe(root1.user.id);
    expect(childPromoted.rootAdmin).toBe(false);
    expect(childPromoted.canManage).toBe(true);

    const childSession = await loginByEmail(request, CHILD_EMAIL);
    const grandchildPromoted = await patchUser(request, childSession, grandchildInfo.id, { role: 'ADMIN' }, 200);
    expect(grandchildPromoted.promotedBy).toBe(childInfo.id);
    expect(grandchildPromoted.rootAdmin).toBe(false);
    expect(grandchildPromoted.canManage).toBe(true);

    const branchBPromoted = await patchUser(request, root2, branchBInfo.id, { role: 'ADMIN' }, 200);
    expect(branchBPromoted.promotedBy).toBe(root2.user.id);

    const grandchildSession = await loginByEmail(request, GRANDCHILD_EMAIL);

    // 3. Non-ancestor / cross-branch / upward actions denied with 403 ADMIN_HIERARCHY_FORBIDDEN
    expect(await patchUser(request, childSession, root1.user.id, { role: 'USER' }, 403)).toMatchObject({
      code: 'ADMIN_HIERARCHY_FORBIDDEN',
    });
    expect(await patchUser(request, childSession, branchBInfo.id, { status: 'SUSPENDED' }, 403)).toMatchObject({
      code: 'ADMIN_HIERARCHY_FORBIDDEN',
    });
    expect(await patchUser(request, grandchildSession, childInfo.id, { status: 'SUSPENDED' }, 403)).toMatchObject({
      code: 'ADMIN_HIERARCHY_FORBIDDEN',
    });

    // Root1 can still inspect non-root BranchB (canManage = true for root on non-root admins)
    const branchBSeenByRoot1 = await json<ManagedAdmin>(
      await request.get(api(`/admin/users/${branchBInfo.id}`), bearer(root1)),
    );
    expect(branchBSeenByRoot1.canManage).toBe(true);

    // 4. Promote on existing ADMIN does NOT overwrite promotedBy
    const repromotedGrandchild = await patchUser(request, root1, grandchildInfo.id, { role: 'ADMIN' }, 200);
    expect(repromotedGrandchild.promotedBy).toBe(childInfo.id);

    // 5. Suspending middle admin keeps promotedBy & non-root ancestor chain intact
    const branchBParent = childSession;
    const leafInfo = await findByEmail(request, root1, process.env.E2E_TARGET_EMAIL ?? 'e2e-target@example.test');
    const leafPromoted = await patchUser(request, grandchildSession, leafInfo.id, { role: 'ADMIN' }, 200);
    expect(leafPromoted.promotedBy).toBe(grandchildInfo.id);

    const suspendedGrandchild = await patchUser(request, branchBParent, grandchildInfo.id, { status: 'SUSPENDED' }, 200);
    expect(suspendedGrandchild.status).toBe('SUSPENDED');
    expect(suspendedGrandchild.promotedBy).toBe(childInfo.id);

    const leafWhileMiddleSuspended = await json<ManagedAdmin>(
      await request.get(api(`/admin/users/${leafInfo.id}`), bearer(branchBParent)),
    );
    expect(leafWhileMiddleSuspended.canManage).toBe(true);
    expect(leafWhileMiddleSuspended.promotedBy).toBe(grandchildInfo.id);

    await patchUser(request, branchBParent, grandchildInfo.id, { status: 'ACTIVE' }, 200);
    await patchUser(request, branchBParent, leafInfo.id, { role: 'USER' }, 200);

    // 6. Demoting middle admin re-parents direct children (Grandchild.promotedBy -> Root1.id)
    const demotedChild = await patchUser(request, root1, childInfo.id, { role: 'USER' }, 200);
    expect(demotedChild.role).toBe('USER');
    expect(demotedChild.promotedBy).toBeNull();
    expect(demotedChild.rootAdmin).toBe(false);

    const grandchildAfterReparent = await json<ManagedAdmin>(
      await request.get(api(`/admin/users/${grandchildInfo.id}`), bearer(root1)),
    );
    expect(grandchildAfterReparent.promotedBy).toBe(root1.user.id);
    expect(grandchildAfterReparent.canManage).toBe(true);
  } finally {
    await request.patch(api(`/admin/users/${grandchildInfo.id}`), { ...bearer(root1), data: { role: 'USER' } });
    await request.patch(api(`/admin/users/${grandchildInfo.id}`), { ...bearer(root1), data: { status: 'ACTIVE' } });
    await request.patch(api(`/admin/users/${childInfo.id}`), { ...bearer(root1), data: { role: 'USER' } });
    await request.patch(api(`/admin/users/${childInfo.id}`), { ...bearer(root1), data: { status: 'ACTIVE' } });
    await request.patch(api(`/admin/users/${branchBInfo.id}`), { ...bearer(root2), data: { role: 'USER' } });
    await request.patch(api(`/admin/users/${branchBInfo.id}`), { ...bearer(root2), data: { status: 'ACTIVE' } });
  }
});
