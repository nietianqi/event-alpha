import { routeTo } from '../hooks/useRoute';
import { formatDateTime, formatPercent } from '../lib/format';
import { MethodLink, Notice } from './ui';

const CURRENCIES = { US: 'USD', JP: 'JPY', CN: 'CNY' };
const MONEY_FIELDS = ['CASH_PER_SHARE', 'UNAFFECTED_PRICE', 'MAX_AMOUNT'];

export function formatTerm(field, market) {
  if (field.type !== 'number') return field.value;
  const text = Number(field.value).toLocaleString('en-US', { maximumFractionDigits: 6 });
  return MONEY_FIELDS.includes(field.field) ? `${text} ${CURRENCIES[market] ?? ''}` : text;
}

/** Opens the document with the quoted words highlighted, in browsers that support text fragments. */
export function quoteLink(field) {
  if (!field.url.endsWith('.htm') || field.offset === null) return field.url;
  const words = field.quote.split(' ').slice(2, 9).join(' ');
  return `${field.url}#:~:text=${encodeURIComponent(words).replace(/-/g, '%2D')}`;
}

export const formatProbability = (value) => (Number.isFinite(value) ? `${(value * 100).toFixed(1)}%` : '—');

function Deal({ deal }) {
  const rows = [
    ['毛价差', formatPercent(deal.gross ?? NaN)],
    ['盈亏平衡完成概率', deal.locked ? null : formatProbability(deal.breakEven)],
    ['单利年化', formatPercent(deal.annualized ?? NaN)],
  ];
  return (
    <>
      <dl className="mt-3 grid grid-cols-3 divide-x divide-line rounded-md border border-line bg-sunken">
        {rows.map(([label, value]) => (
          <div key={label} className="min-w-0 px-3 py-2">
            <dt className="text-xs text-muted">{label}</dt>
            <dd className="mt-0.5 text-lg font-semibold tabular-nums">
              {value ?? <a className="text-sm font-medium text-accent hover:underline" href={routeTo('plans', { from: 'spread' })}>Pro</a>}
            </dd>
          </div>
        ))}
      </dl>
      <p className="mt-2 tabular-nums">
        {[deal.cash && `现金对价 ${deal.cash}`, deal.exchangeRatio && `换股比例 ${deal.exchangeRatio}`, deal.endDate && `预计结束 ${deal.endDate}`].filter(Boolean).join('，')}
      </p>
      <p className="mt-2 text-xs text-muted">
        {deal.priceDate && `股价为 ${deal.priceDate} 收盘价，来源 ${deal.priceSource}。`}
        {!deal.locked && '盈亏平衡概率假设交易失败后股价回到公告前水平。'}
        {deal.missing.length > 0 && ` 缺少：${deal.missing.join('、')}。`}{' '}
        <MethodLink to="spread">价差和年化怎么算</MethodLink>，<MethodLink to="break-even">盈亏平衡怎么算</MethodLink>
      </p>
    </>
  );
}

export default function TermsSection({ terms, market }) {
  return (
    <>
      {terms.hold && <div className="mb-3"><Notice>{terms.hold}</Notice></div>}
      {terms.locked && (
        <p className="mb-3 text-muted">
          已复核 {terms.fieldCount} 项条款。{terms.opensAt ? `部分内容和原文摘录将在 ${formatDateTime(terms.opensAt)} 免费开放，Pro 立即可见。` : '公告前股价在 Pro 套餐提供。'}{' '}
          <a className="font-medium text-accent hover:underline" href={routeTo('plans', { from: 'terms' })}>查看套餐</a>
        </p>
      )}
      {terms.fields.length > 0 && (
        <dl className="space-y-3">
          {terms.fields.map((field) => (
            <div key={field.field}>
              <div className="flex items-baseline justify-between gap-3">
                <dt>{field.label}</dt>
                <dd className="font-semibold tabular-nums">{formatTerm(field, market)}</dd>
              </div>
              <dd className="mt-1 break-words border-l-2 border-line pl-2 text-xs text-muted">
                “{field.quote}” <a className="whitespace-nowrap text-accent hover:underline" href={quoteLink(field)} target="_blank" rel="noreferrer">{field.document}</a>
              </dd>
            </div>
          ))}
        </dl>
      )}
      {terms.deal && <Deal deal={terms.deal} />}
      <p className="mt-2 text-xs text-muted">人工复核时间：{formatDateTime(terms.reviewedAt)}。<MethodLink to="terms">条款怎么复核</MethodLink></p>
    </>
  );
}
