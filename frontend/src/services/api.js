const TOKEN_KEY = 'event-alpha-token';
const TIMEOUT_MS = 15000;

export class ApiError extends Error {
  constructor(message, status) {
    super(message);
    this.status = status;
  }
}

export const getToken = () => localStorage.getItem(TOKEN_KEY);

export function setToken(token) {
  if (token) {
    localStorage.setItem(TOKEN_KEY, token);
  } else {
    localStorage.removeItem(TOKEN_KEY);
  }
}

async function send(path, { body, signal } = {}) {
  const token = getToken();
  const timeout = AbortSignal.timeout(TIMEOUT_MS);
  let response;
  try {
    response = await fetch(path, {
      method: body ? 'POST' : 'GET',
      headers: {
        ...(body && { 'Content-Type': 'application/json' }),
        ...(token && { Authorization: `Bearer ${token}` }),
      },
      body: body && JSON.stringify(body),
      signal: signal ?? timeout,
    });
  } catch (error) {
    if (error.name === 'AbortError') throw error;
    throw new ApiError('连接不上后端服务，请确认它正在运行', 0);
  }
  if (!response.ok) {
    const payload = await response.json().catch(() => ({}));
    const fallback = response.status >= 500 ? '后端服务没有响应，请确认它正在运行' : `请求失败（${response.status}）`;
    throw new ApiError(payload.error ?? fallback, response.status);
  }
  return response;
}

const request = async (path, options) => (await send(path, options)).json();

const post = (path, body = {}) => request(path, { body });

export function queryString(params) {
  const entries = Object.entries(params).filter(([, value]) => value !== undefined && value !== null && value !== '' && value !== 'ALL');
  return entries.length ? `?${new URLSearchParams(entries)}` : '';
}

export const api = {
  get: (path, signal) => request(path, { signal }),

  sendCode: (email) => post('/api/auth/send-code', { email }),
  register: (email, code, password) => post('/api/auth/register', { email, code, password }),
  login: (email, password) => post('/api/auth/login', { email, password }),
  logout: () => post('/api/auth/logout'),
  updateNickname: (nickname) => post('/api/auth/me', { nickname }),

  saveAlert: (rule) => post('/api/v1/alerts/rules', rule),
  deleteAlert: (id) => post('/api/v1/alerts/rules/delete', { id }),
  saveWatch: (item) => post('/api/v1/watchlist/rules', item),
  deleteWatch: (id) => post('/api/v1/watchlist/rules/delete', { id }),
  markRead: (id) => post('/api/v1/notifications/read', { id }),
  markAllRead: () => post('/api/v1/notifications/read-all'),

  saveEmailSettings: (settings) => post('/api/v1/email/settings', settings),
  unsubscribe: (token) => post('/api/v1/email/unsubscribe', { token }),

  reviewTerms: (decision) => post('/api/v1/review/terms', decision),
  startAudit: () => post('/api/v1/review/audit/start'),
  judgeAudit: (eventId, verdict) => post('/api/v1/review/audit', { eventId, verdict }),

  startCheckout: (plan, cycle) => post('/api/v1/billing/checkout/start', { plan, cycle }),
  refreshSources: () => post('/api/v1/ingestion/refresh'),

  async exportEvents(filters) {
    const blob = await (await send(`/api/events/export${queryString(filters)}`)).blob();
    const link = document.createElement('a');
    link.href = URL.createObjectURL(blob);
    link.download = 'event-alpha.csv';
    link.click();
    setTimeout(() => URL.revokeObjectURL(link.href), 1000);
  },
};

/** Records upgrade steps for the conversion report. A failure must never get in the user's way. */
export function trackFunnel(step, source) {
  let sessionId = sessionStorage.getItem('event-alpha-funnel');
  if (!sessionId) {
    sessionId = Array.from(crypto.getRandomValues(new Uint32Array(3)), (part) => part.toString(36)).join('');
    sessionStorage.setItem('event-alpha-funnel', sessionId);
  }
  post('/api/v1/metrics/funnel/track', { step, source, sessionId }).catch(() => {});
}
