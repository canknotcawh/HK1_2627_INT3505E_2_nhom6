import { expect, type APIRequestContext, type APIResponse, type Page } from '@playwright/test';
import { randomUUID } from 'node:crypto';

export const readerUrl = () => process.env.E2E_READER_URL ?? 'http://localhost:5173';
export const adminUrl = () => process.env.E2E_ADMIN_URL ?? 'http://localhost:5175';
export const api = (path: string) =>
  (process.env.E2E_API_URL ?? 'http://localhost:8080').replace(/\/$/, '') + '/api/v1' + path;

export type Role = 'READER' | 'ADMIN' | 'TARGET';

export function credentials(role: Role) {
  const email = process.env['E2E_' + role + '_EMAIL'];
  const password = process.env['E2E_' + role + '_PASSWORD'];
  if (!email || !password) throw new Error('Set E2E_' + role + '_EMAIL and E2E_' + role + '_PASSWORD');
  return { email, password };
}

export interface User {
  id: string;
  fullName: string;
  email: string;
  role: string;
}

interface Session {
  accessToken: string;
  refreshToken: string;
  user: User;
}

export interface Book {
  id: string;
  title: string;
  status: string;
  availableCopies: number;
}

export interface ResultPage<T> {
  content: T[];
}

export async function json<T>(response: Pick<APIResponse, 'url' | 'status' | 'json'>, status = 200): Promise<T> {
  const url = new URL(response.url());
  expect(response.status(), url.pathname).toBe(status);
  return response.json() as Promise<T>;
}

export function session(request: APIRequestContext, role: Role) {
  return request.post(api('/public/auth/login'), { data: credentials(role) }).then(response => json<Session>(response));
}

export const bearer = (session: Session) => ({
  headers: { Authorization: 'Bearer ' + session.accessToken },
});

export function newTitle() {
  return 'Playwright ' + randomUUID();
}

export async function createBook(request: APIRequestContext, admin: Session, totalCopies = 2) {
  return json<Book>(await request.post(api('/admin/books'), {
    ...bearer(admin),
    data: { title: newTitle(), totalCopies, language: 'vi', pageCount: 1 },
  }), 201);
}

export async function retireBook(request: APIRequestContext, admin: Session, book: Book) {
  await expect(await request.patch(api('/admin/books/' + book.id), { ...bearer(admin), data: { status: 'RETIRED' } })).toBeOK();
}

export async function loginForm(page: Page, role: Role) {
  await page.getByPlaceholder('Email', { exact: true }).fill(credentials(role).email);
  await page.getByPlaceholder('Mật khẩu', { exact: true }).fill(credentials(role).password);
  await page.getByRole('button', { name: 'Đăng nhập', exact: true }).click();
}
