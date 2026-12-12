import http from 'k6/http';

export const api = (__ENV.E2E_API_URL || 'https://lms-api-production-8e78628b.up.railway.app').replace(/\/$/, '') + '/api/v1';
export const readerWeb = __ENV.E2E_READER_URL || 'https://lms-staging-main-web.vercel.app';
export const adminWeb = __ENV.E2E_ADMIN_URL || 'https://lms-staging-admin-web.vercel.app';
export const previewBookId = __ENV.PREVIEW_BOOK_ID || 'ec1a3689-7938-4027-8766-644e5adf88c3';
export const stats = ['min', 'med', 'p(95)', 'p(99)', 'max', 'count'];

export function accounts() {
  return JSON.parse(__ENV.STAGING_MEASURE_ACCOUNTS || '{}');
}

export function requireStatus(response, expected, operation) {
  if (response.status !== expected) {
    throw new Error(`${operation}: expected HTTP ${expected}, got ${response.status}`);
  }
  return response.json();
}

export function write(method, path, data, headers = {}, params = {}) {
  return http.request(method, api + path, data === undefined ? null : JSON.stringify(data), {
    ...params, headers: { ...headers, 'Content-Type': 'application/json' },
  });
}

export function signIn(account) {
  if (!account?.email || !account?.password) throw new Error('Missing staging test account');
  const session = requireStatus(write('POST', '/public/auth/login', account), 200, 'Staging login');
  return { Authorization: `Bearer ${session.accessToken}` };
}
