import { formatClock, formatDate } from '../lib/format';
import { ScoreBadge, Tag } from './ui';

/** SEC filers without a listed stock have no ticker. */
export const displayTicker = (ticker) => (ticker.startsWith('CIK') ? '无代码' : ticker);

export default function EventRow({ event, active, onOpen, showMarket = true, showDate = false }) {
  return (
    <button
      type="button"
      onClick={() => onOpen(event.id)}
      aria-current={active || undefined}
      className={`grid w-full grid-cols-[auto_minmax(0,1fr)_auto] items-center gap-x-3 border-b border-line px-3 py-2 text-left last:border-b-0 hover:bg-sunken focus-visible:-outline-offset-2 sm:grid-cols-[auto_6.5rem_minmax(0,1fr)_auto] sm:px-4 ${
        active ? 'bg-accent-soft hover:bg-accent-soft' : ''
      }`}
    >
      <ScoreBadge score={event.score} />
      <span className="hidden min-w-0 sm:block">
        <span className="block truncate font-semibold tabular-nums">{displayTicker(event.ticker)}</span>
        {showMarket && <span className="block text-xs text-muted">{event.market.label}</span>}
      </span>
      <span className="min-w-0">
        <span className="flex items-baseline gap-2">
          <span className="shrink-0 font-semibold tabular-nums sm:hidden">{displayTicker(event.ticker)}</span>
          <span className="truncate font-medium">{event.companyName}</span>
        </span>
        <span className="block truncate text-muted">{event.eventType}</span>
      </span>
      <span className="flex flex-col items-end gap-1">
        <time dateTime={event.publishedAt} className="tabular-nums text-muted">{showDate && `${formatDate(event.publishedAt)} `}{formatClock(event.publishedAt)}</time>
        <Tag tone={event.manualReview ? 'warm' : 'plain'}>{event.eventLabel}</Tag>
      </span>
    </button>
  );
}
