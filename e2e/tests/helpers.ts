import { deflateSync } from "node:zlib";
import { expect, type APIRequestContext, type Page } from "@playwright/test";

export const API = process.env.LMS_API ?? "http://localhost:8080";
export const MAILPIT = process.env.LMS_MAILPIT ?? "http://localhost:8025";
export const PASSWORD = "E2e@Pass123!";

export type TestUser = { email: string; fullName: string; accessToken: string; refreshToken: string };

/** Anh PNG hop le (mau don, 64x64) tao tai cho, khong can tep mau. */
export function makePng(size = 64): Buffer {
  const crcTable = Array.from({ length: 256 }, (_, n) => {
    let c = n;
    for (let k = 0; k < 8; k++) c = c & 1 ? 0xedb88320 ^ (c >>> 1) : c >>> 1;
    return c >>> 0;
  });
  const crc = (buf: Buffer) => {
    let c = 0xffffffff;
    for (const b of buf) c = crcTable[(c ^ b) & 0xff] ^ (c >>> 8);
    return (c ^ 0xffffffff) >>> 0;
  };
  const chunk = (type: string, data: Buffer) => {
    const body = Buffer.concat([Buffer.from(type), data]);
    const out = Buffer.alloc(body.length + 8);
    out.writeUInt32BE(data.length, 0);
    body.copy(out, 4);
    out.writeUInt32BE(crc(body), body.length + 4);
    return out;
  };
  const header = Buffer.alloc(13);
  header.writeUInt32BE(size, 0);
  header.writeUInt32BE(size, 4);
  header[8] = 8; // 8 bit
  header[9] = 2; // RGB
  const row = Buffer.concat([Buffer.from([0]), Buffer.alloc(size * 3, 0x9a)]);
  const raw = Buffer.concat(Array.from({ length: size }, () => row));
  return Buffer.concat([
    Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]),
    chunk("IHDR", header),
    chunk("IDAT", deflateSync(raw)),
    chunk("IEND", Buffer.alloc(0)),
  ]);
}

async function otpFor(request: APIRequestContext, email: string): Promise<string> {
  for (let i = 0; i < 20; i++) {
    const found = await request.get(`${MAILPIT}/api/v1/search`, { params: { query: `to:${email}` } });
    const messages = (await found.json()).messages ?? [];
    if (messages.length) {
      const detail = await request.get(`${MAILPIT}/api/v1/message/${messages[0].ID}`);
      const text: string = (await detail.json()).Text ?? "";
      const code = text.match(/\b(\d{6})\b/);
      if (code) return code[1];
    }
    await new Promise((r) => setTimeout(r, 500));
  }
  throw new Error(`Khong thay email OTP gui toi ${email} trong Mailpit`);
}

/** Dang ky that qua API, lay ma OTP tu Mailpit, xac thuc roi dang nhap. */
export async function createUser(request: APIRequestContext, label = "doc-gia"): Promise<TestUser> {
  const email = `e2e-${label}-${Date.now()}-${Math.floor(Math.random() * 1e4)}@example.test`;
  const fullName = "Nguyen Van E2E";
  const register = await request.post(`${API}/api/v1/public/auth/register`, { data: { email, password: PASSWORD, fullName } });
  expect(register.status()).toBe(200);
  const code = await otpFor(request, email);
  const confirm = await request.post(`${API}/api/v1/public/auth/email-verification/confirm`, { data: { email, code } });
  expect(confirm.status()).toBe(200);
  const login = await request.post(`${API}/api/v1/public/auth/login`, { data: { email, password: PASSWORD } });
  expect(login.status()).toBe(200);
  const body = await login.json();
  return { email, fullName, accessToken: body.accessToken, refreshToken: body.refreshToken };
}

/** Dat san phien dang nhap vao trinh duyet truoc khi trang nap. */
export async function signIn(page: Page, user: TestUser) {
  await page.addInitScript(([access, refresh]) => {
    localStorage.setItem("lms.accessToken", access);
    localStorage.setItem("lms.refreshToken", refresh);
  }, [user.accessToken, user.refreshToken]);
}
