import { routeTo } from '../hooks/useRoute';
import { formatDateTime } from '../lib/format';
import { formatTerm, quoteLink } from './TermsSection';
import { MethodLink, Notice, Tag } from './ui';

export function DealStatus({ deal }) {
  return <Tag tone={deal.status === 'OVERDUE' ? 'warm' : 'accent'}>{deal.statusLabel}</Tag>;
}

function Quote({ source }) {
  return (
    <span className="mt-1 block break-words border-l-2 border-line pl-2 text-xs text-muted">
      “{source.quote}” <a className="whitespace-nowrap text-accent hover:underline" href={quoteLink(source)} target="_blank" rel="noreferrer">{source.document}</a>
    </span>
  );
}

function Filing({ item, current }) {
  if (item.eventId === current) return <span className="break-words font-medium">{item.title}（本公告）</span>;
  const link = item.eventId ? { href: routeTo('events', { id: item.eventId }) } : { href: item.sourceUrl, target: '_blank', rel: 'noreferrer' };
  return <a className="break-words text-accent hover:underline" {...link}>{item.title}</a>;
}

/** All filings of one deal: what each of them changed, and the outcome. */
export default function DealProgress({ deal, eventId, market }) {
  const value = (change, amount) => (amount === null ? '无' : formatTerm({ ...change, value: amount }, market));
  return (
    <>
      <div className="flex flex-wrap items-center gap-2">
        <DealStatus deal={deal} />
        <span className="text-muted">
          {deal.outcome
            ? `${deal.outcome.date}，从宣布起 ${deal.outcome.days} 天${deal.outcome.reasonLabel ? `，${deal.outcome.reasonLabel}` : ''}`
            : `宣布于 ${formatDateTime(deal.announcedAt)}`}
          ，提价 {deal.raises} 次，延期 {deal.extensions} 次
        </span>
        <span className="text-xs"><MethodLink to="progress">状态怎么确定</MethodLink></span>
      </div>
      {deal.hold && <div className="mt-2"><Notice>{deal.hold}</Notice></div>}
      <ol className="mt-3 space-y-3">
        {[...deal.steps].reverse().map((step) => (
          <li key={step.sourceUrl} className="border-l-2 border-accent pl-3">
            <p className="font-medium">{step.labels.join('、')}</p>
            <p><Filing item={step} current={eventId} /></p>
            <p className="text-xs text-muted">公告 {formatDateTime(step.publishedAt)} · {step.firstSeenBasis === 'live' ? '首次采集' : '快照保存'} {formatDateTime(step.firstSeenAt)}</p>
            {step.changes.map((change) => (
              <div key={change.field} className="mt-1.5">
                <span>{change.label}：<span className="tabular-nums">{value(change, change.from)} → <b className="font-semibold">{value(change, change.to)}</b></span></span>
                {change.source && <Quote source={change.source} />}
              </div>
            ))}
            {step.source && <Quote source={step.source} />}
          </li>
        ))}
      </ol>
      {deal.locked && (
        <p className="mt-3 text-muted">
          {deal.opensAt ? `最近变更的内容和原文摘录将在 ${formatDateTime(deal.opensAt)} 免费开放，Pro 立即可见。` : '公告前股价的变更在 Pro 套餐提供。'}{' '}
          <a className="font-medium text-accent hover:underline" href={routeTo('plans', { from: 'deal' })}>查看套餐</a>
        </p>
      )}
      {deal.filings.length > 0 && (
        <details className="mt-3">
          <summary className="cursor-pointer text-muted">同期相关公告 {deal.filings.length} 份</summary>
          <ul className="mt-1 max-h-60 space-y-1 overflow-y-auto">
            {deal.filings.map((item) => <li key={item.eventId}><span className="text-xs text-muted">{formatDateTime(item.publishedAt)}</span> <Filing item={item} current={eventId} /></li>)}
          </ul>
        </details>
      )}
    </>
  );
}
