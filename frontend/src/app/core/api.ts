// API calls: same origin, session cookie and CSRF token in a header (never stored in localStorage).
let csrfToken: string | null = null;

export class ApiError extends Error {
  constructor(public readonly status: number, message: string, public readonly offline = false) {
    super(message);
  }
}

async function getToken(): Promise<string> {
  if (!csrfToken) {
    let r: Response;
    try {
      r = await fetch('/api/csrf', { credentials: 'same-origin', cache: 'no-store' });
    } catch {
      throw new ApiError(0, 'Sem conexão.', true);
    }
    if (!r.ok) throw new ApiError(r.status, 'Não foi possível falar com o servidor.');
    csrfToken = (await r.json()).token as string;
  }
  return csrfToken;
}

export function forgetToken(): void {
  csrfToken = null;
}

async function request<T>(method: string, path: string, body?: unknown, retry = true): Promise<T> {
  const options: RequestInit = { method, credentials: 'same-origin', headers: {}, cache: 'no-store' };
  const headers = options.headers as Record<string, string>;
  if (method !== 'GET') headers['X-XSRF-TOKEN'] = await getToken();
  if (body instanceof FormData) {
    options.body = body;
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    options.body = JSON.stringify(body);
  }
  let r: Response;
  try {
    r = await fetch(path, options);
  } catch {
    throw new ApiError(0, 'Sem conexão.', true);
  }
  // Stale CSRF token: fetch a new one and try once more.
  if (r.status === 403 && method !== 'GET' && retry) {
    csrfToken = null;
    return request<T>(method, path, body, false);
  }
  if (!r.ok) {
    let message = 'Algo deu errado. Tente de novo.';
    try {
      message = (await r.json()).error || message;
    } catch { /* body is not JSON */ }
    throw new ApiError(r.status, message);
  }
  const type = r.headers.get('content-type') || '';
  if (r.status === 204 || !type.includes('application/json')) return null as T;
  return (await r.json()) as T;
}

export const api = {
  get: <T>(p: string) => request<T>('GET', p),
  post: <T>(p: string, body?: unknown) => request<T>('POST', p, body ?? {}),
  put: <T>(p: string, body: unknown) => request<T>('PUT', p, body),
  delete: <T>(p: string) => request<T>('DELETE', p),
};
