import { useState } from 'react';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { formatDateTime, formatPercent } from '../lib/format';
import { displayTicker } from './EventRow';
import { formatProbability } from './TermsSection';
import { Empty, MethodLink, Notice, QueryState, Tabs } from './ui';

const VIEWS = [
  { code: 'signal', label: '平台信号回测', note: '从本站实际采集到公告、或条款首次通过复核的时间开始计算，已扣除成本。' },
  { code: 'reaction', label: '公告后市场表现', note: '从官方公告时间开始计算，未扣成本。只描述市场反应，不是按本站信号能够得到的收益。' },
];
const PARTS = [{ code: 'all', label: '全部样本' }, { code: 'inSample', label: '前段 70%' }, { code: 'outOfSample', label: '后段 30%' }];

function Statistics({ rows, minSample }) {
  return (
    <div className="overflow-x-auto">
      <table className="w-full min-w-[560px] text-left tabular-nums">
        <thead className="bg-sunken text-xs text-muted">
          <tr>{['窗口', '样本', '超额收益中位数', '25% 至 75% 分位', '胜率', '胜率 95% 区间'].map((label) => <th key={label} scope="col" className="px-4 py-2 font-medium">{label}</th>)}</tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={row.horizon} className="border-t border-line">
              <th scope="row" className="px-4 py-2 font-medium">T+{row.horizon}</th>
              <td className="px-4 py-2">{row.n}</td>
              {row.winRate === undefined ? (
                <td colSpan={4} className="px-4 py-2 text-muted">样本少于 {minSample}，只列案例</td>
              ) : (
                <>
                  <td className="px-4 py-2 font-semibold">{formatPercent(row.median)}</td>
                  <td className="px-4 py-2">{formatPercent(row.p25)} 至 {formatPercent(row.p75)}</td>
                  <td className="px-4 py-2">{formatProbability(row.winRate)}</td>
                  <td className="px-4 py-2">{formatProbability(row.winRateLow)} 至 {formatProbability(row.winRateHigh)}</td>
                </>
              )}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function Cases({ group, horizons }) {
  return (
    <div className="overflow-x-auto border-t border-line">
      <table className="w-full min-w-[560px] text-left tabular-nums">
        <caption className="px-4 py-2 text-left font-semibold">最近案例</caption>
        <thead className="bg-sunken text-xs text-muted">
          <tr>{['公司', '起算时间', '入场日', ...horizons.map((days) => `T+${days}`)].map((label) => <th key={label} scope="col" className="px-4 py-2 font-medium">{label}</th>)}</tr>
        </thead>
        <tbody>
          {group.cases.map((item) => (
            <tr key={item.eventId} className="border-t border-line">
              <th scope="row" className="px-4 py-2 font-medium">
                <a className="hover:underline" href={routeTo('events', { id: item.eventId })}>{displayTicker(item.ticker)} {item.companyName}</a>
                {item.seriesEnded && <span className="block text-xs font-normal text-muted">期间停止交易，按最后收盘价计算</span>}
              </th>
              <td className="whitespace-nowrap px-4 py-2">{formatDateTime(item.startAt)}</td>
              <td className="whitespace-nowrap px-4 py-2">{item.entryDate}</td>
              {item.excess.map((value, index) => <td key={horizons[index]} className="px-4 py-2">{value === null ? '未到期' : formatPercent(value)}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
}

function Group({ group, report }) {
  const [part, setPart] = useState('all');
  const [viewCode, setView] = useState('signal');
  const view = group[viewCode];
  return (
    <section className="card overflow-hidden">
      <header className="flex flex-wrap items-baseline justify-between gap-x-4 border-b border-line px-4 py-3">
        <h2 className="font-semibold">{group.marketLabel} · {group.label}</h2>
        <p className="text-muted">公告 {view.events} 条，有行情可计算 {view.sample} 条{view.missingPrices > 0 && `，缺行情 ${view.missingPrices} 条`}</p>
      </header>
      <Tabs label="统计口径" items={VIEWS} value={viewCode} onChange={setView} />
      <p className="px-4 py-3 text-muted">
        {VIEWS.find((item) => item.code === viewCode).note}
        {viewCode === 'signal' && group.importedEvents > 0 && ` 另有 ${group.importedEvents} 条来自旧快照，采集时间不明，没有计入。`}
      </p>
      {report.locked && (
        <p className="px-4 py-3 text-muted">
          收益分布和案例在 Pro 套餐提供。 <a className="font-medium text-accent hover:underline" href={routeTo('plans', { from: 'performance' })}>查看套餐</a>
        </p>
      )}
      {!report.locked && view.sample > 0 && (
        <>
          <Tabs label="样本区间" items={PARTS} value={part} onChange={setPart} />
          <Statistics rows={view[part]} minSample={report.minSample} />
          <Cases group={view} horizons={report.horizons} />
        </>
      )}
    </section>
  );
}

export default function Performance() {
  const { scope } = useSession();
  const query = useQuery('/api/v1/performance', { scope });
  const report = query.data;
  return (
    <QueryState query={query}>
      {report && (
        <div className="space-y-4">
          {!report.priceSource && <Notice>还没有接入已授权的行情，暂时只能显示公告数量，不能计算收益。</Notice>}
          {report.groups.length === 0 && <div className="card"><Empty title="还没有可统计的公告">回购决定会自动计入；并购需要先复核条款，确认公告公司是被收购方。</Empty></div>}
          {report.groups.map((group) => <Group key={`${group.kind}-${group.market}`} group={group} report={report} />)}
          <p className="text-xs leading-relaxed text-muted">
            口径：起算时间在开盘前的按当日开盘价入场，盘中和盘后的按下一交易日开盘价入场；T+n 为入场起第 n 个交易日收盘。
            收益减去同期市场指数；平台信号回测再扣除 {report.costBps} 个基点的双边成本（假设值）。同一公司 30 天内的重复公告只计第一条。
            {report.priceSource && ` 行情来源：${report.priceSource}。`} 过去的表现不代表未来。 <MethodLink to="performance">完整统计方法</MethodLink>
          </p>
        </div>
      )}
    </QueryState>
  );
}
