const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '';
const API_TIMEOUT_MS = 12000;

function withTimeout(signal) {
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), API_TIMEOUT_MS);

  if (signal) {
    signal.addEventListener(
      'abort',
      () => controller.abort(),
      { once: true }
    );
  }

  return {
    signal: controller.signal,
    clear: () => clearTimeout(timeoutId),
  };
}

function buildError(response, payload) {
  if (payload?.message) {
    return new Error(`${payload.message} (${response.status})`);
  }
  return new Error(`Request failed: ${response.status}`);
}

async function request(path, options = {}) {
  const timeout = withTimeout(options.signal);

  let response;
  try {
    response = await fetch(`${API_BASE}${path}`, {
      signal: timeout.signal,
    });
  } finally {
    timeout.clear();
  }

  if (!response.ok) {
    let payload = null;
    try {
      payload = await response.json();
    } catch (parseError) {
      payload = null;
    }
    throw buildError(response, payload);
  }

  return response.json();
}

function buildQuery(filters) {
  const params = new URLSearchParams();
  Object.entries(filters).forEach(([key, value]) => {
    if (value && value !== 'ALL') {
      params.set(key, value);
    }
  });
  const query = params.toString();
  return query ? `?${query}` : '';
}

export const api = {
  getDashboard: (signal) => request('/api/dashboard', { signal }),
  getEvents: (filters, signal) => request(`/api/events${buildQuery(filters)}`, { signal }),
  getEvent: (id, signal) => request(`/api/events/${id}`, { signal }),
  getCalendar: (signal) => request('/api/calendar', { signal }),
  getWatchlist: (signal) => request('/api/watchlist', { signal }),
  getBrief: (signal) => request('/api/brief', { signal }),
  getAlerts: (signal) => request('/api/alerts', { signal }),
  getTemplates: (signal) => request('/api/templates', { signal }),
};
