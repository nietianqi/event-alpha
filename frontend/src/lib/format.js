const MARKET_ZONES = { US: 'America/New_York', JP: 'Asia/Tokyo', CN: 'Asia/Shanghai', HK: 'Asia/Hong_Kong' };
const MARKET_PLACES = { US: '纽约', JP: '东京', CN: '北京', HK: '香港' };

const clock = new Intl.DateTimeFormat('zh-CN', { hour: '2-digit', minute: '2-digit', hour12: false });
const day = new Intl.DateTimeFormat('zh-CN', { month: 'numeric', day: 'numeric', weekday: 'short' });
const full = new Intl.DateTimeFormat('zh-CN', {
  year: 'numeric', month: '2-digit', day: '2-digit', hour: '2-digit', minute: '2-digit', hour12: false,
});

const isTime = (value) => Boolean(value) && !Number.isNaN(Date.parse(value));

export const formatClock = (value) => (isTime(value) ? clock.format(new Date(value)) : '—');
export const formatDateTime = (value) => (isTime(value) ? full.format(new Date(value)) : '—');
export const formatDate = (value) => (isTime(value) ? new Date(value).toLocaleDateString('zh-CN') : '—');

export function formatDay(value) {
  const date = new Date(value);
  const today = new Date();
  const yesterday = new Date();
  yesterday.setDate(today.getDate() - 1);
  const label = day.format(date);
  if (date.toDateString() === today.toDateString()) return `今天 ${label}`;
  if (date.toDateString() === yesterday.toDateString()) return `昨天 ${label}`;
  return label;
}

export function formatAgo(value) {
  if (!isTime(value)) return '暂无';
  const minutes = Math.floor((Date.now() - Date.parse(value)) / 60000);
  if (minutes < 1) return '刚刚';
  if (minutes < 60) return `${minutes} 分钟前`;
  if (minutes < 48 * 60) return `${Math.floor(minutes / 60)} 小时前`;
  return `${Math.floor(minutes / 1440)} 天前`;
}

export function formatMarketTime(value, market) {
  const zone = MARKET_ZONES[market];
  if (!zone || !isTime(value)) return '';
  const text = new Intl.DateTimeFormat('zh-CN', {
    month: 'numeric', day: 'numeric', hour: '2-digit', minute: '2-digit', hour12: false, timeZone: zone,
  }).format(new Date(value));
  return `${MARKET_PLACES[market]} ${text}`;
}

export const formatPercent = (ratio) =>
  (Number.isFinite(ratio) ? `${ratio > 0 ? '+' : ''}${(ratio * 100).toFixed(2)}%` : '—');

export const formatCny = (amount) => `¥${Number(amount).toLocaleString('zh-CN')}`;
