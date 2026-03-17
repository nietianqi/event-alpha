const API_BASE = import.meta.env.VITE_API_BASE_URL ?? '';

async function request(path) {
  const response = await fetch(`${API_BASE}${path}`);
  if (!response.ok) {
    throw new Error(`请求失败：${response.status}`);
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
  getDashboard: () => request('/api/dashboard'),
  getEvents: (filters) => request(`/api/events${buildQuery(filters)}`),
  getEvent: (id) => request(`/api/events/${id}`),
  getCalendar: () => request('/api/calendar'),
  getWatchlist: () => request('/api/watchlist'),
  getBrief: () => request('/api/brief'),
  getAlerts: () => request('/api/alerts'),
  getTemplates: () => request('/api/templates'),
};