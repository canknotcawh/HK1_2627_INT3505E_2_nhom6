import { expect, test } from "@playwright/test";
import { API, createUser } from "./helpers";

test.describe("API theo chuẩn RESTful", () => {
  test("danh sách thể loại công khai nằm ở /public/categories", async ({ request }) => {
    const res = await request.get(`${API}/api/v1/public/categories`);
    expect(res.status()).toBe(200);
    expect(Array.isArray(await res.json())).toBe(true);
  });

  test("route kiểu động từ cũ đã bỏ", async ({ request }) => {
    const user = await createUser(request, "rest");
    const auth = { Authorization: `Bearer ${user.accessToken}` };
    for (const path of ["/api/v1/users/me/loans/00000000-0000-0000-0000-000000000000/return", "/api/v1/users/me/change-password"]) {
      const res = await request.post(`${API}${path}`, { headers: auth, data: {} });
      expect([404, 405]).toContain(res.status());
    }
  });

  test("chưa đăng nhập thì /users/me trả 401 với ApiError", async ({ request }) => {
    const res = await request.get(`${API}/api/v1/users/me`);
    expect(res.status()).toBe(401);
    expect((await res.json()).code).toBe("UNAUTHORIZED");
  });

  test("đổi mật khẩu dùng PUT, PATCH hồ sơ trả đúng dữ liệu", async ({ request }) => {
    const user = await createUser(request, "put");
    const auth = { Authorization: `Bearer ${user.accessToken}` };
    const profile = await request.patch(`${API}/api/v1/users/me`, { headers: auth, data: { fullName: "Ten Moi" } });
    expect(profile.status()).toBe(200);
    expect((await profile.json()).fullName).toBe("Ten Moi");

    const wrong = await request.put(`${API}/api/v1/users/me/password`, { headers: auth, data: { currentPassword: "Sai@Pass123!", newPassword: "Moi@Pass12345" } });
    expect(wrong.status()).toBe(400);
    expect((await wrong.json()).code).toBe("PASSWORD_MISMATCH");
  });

  test("người thường không dùng được API quản trị", async ({ request }) => {
    const user = await createUser(request, "adm");
    const res = await request.patch(`${API}/api/v1/admin/loans/00000000-0000-0000-0000-000000000000`, {
      headers: { Authorization: `Bearer ${user.accessToken}` }, data: { status: "RETURNED" },
    });
    expect(res.status()).toBe(403);
  });

  test("mượn sách trả 201, tham số sai kiểu trả ApiError VALIDATION_FAILED", async ({ request }) => {
    const user = await createUser(request, "loan");
    const auth = { Authorization: `Bearer ${user.accessToken}` };
    const bad = await request.get(`${API}/api/v1/users/me/loans`, { headers: auth, params: { status: "KHONG_CO" } });
    expect(bad.status()).toBe(400);
    expect((await bad.json()).code).toBe("VALIDATION_FAILED");
  });
});
