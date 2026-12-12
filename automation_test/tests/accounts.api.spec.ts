import { expect, test } from '@playwright/test';
import { randomUUID } from 'node:crypto';
import { api, bearer, credentials, json, newTitle, session, type ResultPage, type User } from './support';

test('Phân quyền khách, độc giả và admin', async ({ request }) => {
  expect((await request.get(api('/users/me'))).status()).toBe(401);
  const reader = await session(request, 'READER');
  expect(await json<User>(await request.get(api('/users/me'), bearer(reader)))).toMatchObject({
    id: reader.user.id, role: 'USER',
  });
  expect((await request.get(api('/admin/stats/overview'), bearer(reader))).status()).toBe(403);
  await expect(await request.get(api('/admin/stats/overview'), bearer(await session(request, 'ADMIN')))).toBeOK();
});

test('TC-08, TC-14, TC-15 | API đăng nhập, làm mới và thu hồi phiên', async ({ request }) => {
  const path = '/public/auth';
  expect((await request.post(api(path + '/login'), {
    data: { email: credentials('READER').email, password: randomUUID() },
  })).status()).toBe(401);
  const identity = await session(request, 'READER');
  const tokens = await json<{ accessToken: string; refreshToken: string }>(
    await request.post(api(path + '/refresh'), { data: { refreshToken: identity.refreshToken } }),
  );
  expect(tokens.refreshToken).not.toBe(identity.refreshToken);
  expect((await request.post(api(path + '/refresh'), {
    data: { refreshToken: identity.refreshToken },
  })).status()).toBe(401);
  expect(await json<User>(await request.get(api('/users/me'), {
    headers: { Authorization: 'Bearer ' + tokens.accessToken },
  }))).toMatchObject({ id: identity.user.id });
  const data = { refreshToken: tokens.refreshToken };
  expect((await request.post(api(path + '/logout'), { data })).status()).toBe(204);
  expect((await request.post(api(path + '/refresh'), { data })).status()).toBe(401);
});

test('TC-64 | Admin tra sự kiện bảo mật theo độc giả và loại sự kiện', async ({ request }) => {
  const reader = await session(request, 'READER');
  const admin = await session(request, 'ADMIN');
  const eventType = 'CONTEXT_MENU_BLOCKED';
  const details = newTitle();
  const created = await json<{ id: string }>(await request.post(api('/security-events'), {
    ...bearer(reader), data: { eventType, details, severity: 'LOW' },
  }), 202);
  const result = await json<ResultPage<{ id: string }>>(await request.get(api('/admin/security-events'), {
    ...bearer(admin), params: { eventType, userId: reader.user.id },
  }));
  expect(result.content).toContainEqual(expect.objectContaining({
    id: created.id, eventType, details, userId: reader.user.id,
  }));
});

test('TC-02 và TC-03 | Từ chối đăng ký trùng email hoặc mật khẩu ngắn', async ({ request }) => {
  const register = api('/public/auth/register');
  const data = { email: credentials('READER').email, password: 'Lms!Aa9-' + randomUUID(), fullName: newTitle() };
  expect(await json(await request.post(register, { data }), 409))
    .toMatchObject({ code: 'EMAIL_ALREADY_REGISTERED' });
  expect((await request.post(register, {
    data: { ...data, email: randomUUID() + '@example.test', password: 'a' },
  })).status()).toBe(400);
  expect((await session(request, 'READER')).user.email).toBe(data.email);
});

test('Cập nhật hồ sơ độc giả và khôi phục tên ban đầu', async ({ request }) => {
  const reader = await session(request, 'READER');
  const auth = bearer(reader);
  const path = api('/users/me');
  const fullName = newTitle();
  try {
    expect(await json<User>(await request.patch(path, { ...auth, data: { fullName } }))).toMatchObject({ fullName });
    expect(await json<User>(await request.get(path, auth))).toMatchObject({ id: reader.user.id, fullName });
  } finally {
    await expect(await request.patch(path, { ...auth, data: { fullName: reader.user.fullName } })).toBeOK();
  }
});

test('Đặt lại mật khẩu không tiết lộ tài khoản không tồn tại', async ({ request }) => {
  const email = 'playwright-' + randomUUID() + '@example.invalid';
  const response = await json<{ message: string }>(await request.post(api('/public/auth/password-reset/request'), {
    data: { email },
  }));
  expect(response.message).toBe('If the account is eligible, password reset instructions will be sent.');
});

test('TC-61 và TC-62 | API khóa tài khoản và thay đổi quyền quản trị', async ({ request }) => {
  const admin = await session(request, 'ADMIN');
  const target = await session(request, 'TARGET');
  expect(target.user.id).not.toBe(admin.user.id);
  expect(target.user.id).not.toBe((await session(request, 'READER')).user.id);
  expect(target.user.role).toBe('USER');
  const path = '/admin/users/' + target.user.id;
  const action = async (data: { status: 'SUSPENDED' | 'ACTIVE' } | { role: 'ADMIN' | 'USER' }) => json<User & { status: string }>(
    await request.patch(api(path), { ...bearer(admin), data }),
  );
  let suspended = false;
  let promoted = false;
  try {
    const locked = await action({ status: 'SUSPENDED' });
    suspended = true;
    expect(locked.status).toBe('SUSPENDED');
    expect((await request.post(api('/public/auth/login'), { data: credentials('TARGET') })).status()).toBe(403);
    const unlocked = await action({ status: 'ACTIVE' });
    suspended = false;
    expect(unlocked.status).toBe('ACTIVE');
    const elevated = await action({ role: 'ADMIN' });
    promoted = true;
    expect(elevated.role).toBe('ADMIN');
    await expect(await request.get(api('/admin/stats/overview'), bearer(await session(request, 'TARGET')))).toBeOK();
    const demoted = await action({ role: 'USER' });
    promoted = false;
    expect(demoted.role).toBe('USER');
    expect((await request.get(api('/admin/stats/overview'), bearer(await session(request, 'TARGET')))).status()).toBe(403);
  } finally {
    if (promoted) await action({ role: 'USER' });
    if (suspended) await action({ status: 'ACTIVE' });
  }
});
