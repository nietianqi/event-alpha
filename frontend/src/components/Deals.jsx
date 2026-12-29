import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { formatPercent } from '../lib/format';
import { DealStatus } from './DealProgress';
import { displayTicker } from './EventRow';
import { formatProbability } from './TermsSection';
import { Empty, MethodLink, Notice, QueryState } from './ui';

const price = (value) => (value === null || value === undefined ? '—' : value.toFixed(2));
/** Shares have no fixed value, so without a price of the buyer the ratio itself is shown. */
const consideration = (item) => [item.cash && `现金 ${price(item.cash)}`, item.exchangeRatio && `换股 ${item.exchangeRatio}`].filter(Boolean).join(' + ') || '—';

export default function Deals() {
  const { scope, paid } = useSession();
  const query = useQuery('/api/v1/deals', { scope });
  const locked = <a className="text-accent hover:underline" href={routeTo('plans', { from: 'deals' })}>Pro</a>;
  const columns = [
    ['盈亏平衡概率', (deal) => (paid ? <b className="font-semibold">{formatProbability(deal.breakEven)}</b> : locked)],
    ['年化', (deal) => formatPercent(deal.annualized ?? NaN)],
    ['现价', (deal) => price(deal.price)],
    ['对价', (deal) => (deal.offer === null ? consideration(deal) : price(deal.offer))],
    ['预计结束', (deal) => <span className="whitespace-nowrap">{deal.endDate ?? '—'}</span>],
  ];
  return (
    <QueryState query={query}>
      {query.data && !query.data.priceSource && query.data.items.some((item) => item.deal) && (
        <div className="mb-3"><Notice>还没有接入已授权的行情，价差暂时无法计算。你可以打开事件，在计算器里自己填写现价。</Notice></div>
      )}
      <section className="card overflow-hidden">
        {query.data?.items.length === 0 ? (
          <Empty title="还没有已复核的进行中交易">美股公告的条款会自动提取，经人工核对原文后才会出现在这里。</Empty>
        ) : (
          <div className="overflow-x-auto">
            <table className="w-full min-w-[860px] text-left tabular-nums">
              <thead className="bg-sunken text-xs text-muted">
                <tr>{['目标公司', '状态', '毛价差', ...columns.map(([label]) => label), '缺少的数据'].map((label) => <th key={label} scope="col" className="px-4 py-2 font-medium">{label}</th>)}</tr>
              </thead>
              <tbody>
                {query.data?.items.map((item) => (
                  <tr key={item.dealId} className="border-t border-line">
                    <th scope="row" className="px-4 py-2.5 font-medium">
                      <a className="hover:underline" href={routeTo('events', { id: item.eventId })}>{displayTicker(item.ticker)} {item.companyName}</a>
                    </th>
                    <td className="px-4 py-2.5"><DealStatus deal={item} /></td>
                    {item.deal ? (
                      <>
                        <td className="px-4 py-2.5">{formatPercent(item.deal.gross ?? NaN)}</td>
                        {columns.map(([label, read]) => <td key={label} className="px-4 py-2.5">{read(item.deal)}</td>)}
                        <td className="px-4 py-2.5 text-xs text-muted">{item.deal.missing.join('、') || '无'}</td>
                      </>
                    ) : <td colSpan={columns.length + 2} className="px-4 py-2.5 text-xs text-muted">{item.hold}</td>}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        )}
        <p className="border-t border-line px-4 py-3 text-xs text-muted">
          <MethodLink to="spread">毛价差、年化和对价怎么算</MethodLink>，<MethodLink to="break-even">盈亏平衡概率怎么算</MethodLink>，<MethodLink to="progress">状态怎么确定</MethodLink>
        </p>
      </section>
      {query.data?.ended.length > 0 && (
        <section className="card mt-4 overflow-hidden">
          <h2 className="border-b border-line px-4 py-3 font-semibold">已结束的交易 <span className="tabular-nums text-muted">{query.data.ended.length}</span></h2>
          <div className="overflow-x-auto">
            <table className="w-full min-w-[760px] text-left tabular-nums">
              <thead className="bg-sunken text-xs text-muted">
                <tr>{['目标公司', '结果', '结束日期', '经过天数', '提价 / 延期', '最终对价', '终止原因'].map((label) => <th key={label} scope="col" className="px-4 py-2 font-medium">{label}</th>)}</tr>
              </thead>
              <tbody>
                {query.data.ended.map((item) => (
                  <tr key={item.dealId} className="border-t border-line">
                    <th scope="row" className="px-4 py-2.5 font-medium"><a className="hover:underline" href={routeTo('events', { id: item.eventId })}>{displayTicker(item.ticker)} {item.companyName}</a></th>
                    <td className="px-4 py-2.5"><DealStatus deal={item} /></td>
                    <td className="whitespace-nowrap px-4 py-2.5">{item.outcome.date}</td>
                    <td className="px-4 py-2.5">{item.outcome.days}</td>
                    <td className="px-4 py-2.5">{item.raises} / {item.extensions}</td>
                    <td className="px-4 py-2.5">{consideration(item.outcome)}</td>
                    <td className="px-4 py-2.5">{item.outcome.reasonLabel ?? '—'}</td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="border-t border-line px-4 py-3 text-xs text-muted">终止的交易也计入，最终对价是最后一次公告的条件，不含或有价值权。<MethodLink to="progress">统计口径</MethodLink></p>
        </section>
      )}
    </QueryState>
  );
}
