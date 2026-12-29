import { useEffect, useState } from 'react';
import Deals from '../components/Deals';
import { displayTicker } from '../components/EventRow';
import Performance from '../components/Performance';
import { Field, MethodLink, Notice, PageTitle, QueryState, Tabs, Tag } from '../components/ui';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { dealMetrics } from '../lib/arbitrage';
import { formatPercent } from '../lib/format';

const INPUTS = [
  { name: 'price', label: '目标公司现价' },
  { name: 'cash', label: '每股现金对价' },
  { name: 'ratio', label: '换股比例', hint: '每 1 股目标换多少股收购方，纯现金可不填' },
  { name: 'acquirerPrice', label: '收购方现价', hint: '有换股时填写' },
  { name: 'days', label: '距预计完成天数' },
  { name: 'breakPrice', label: '交易失败时的股价', hint: '你的估计，例如公告前收盘价' },
  { name: 'probability', label: '完成概率（%）', hint: '你的估计' },
];
const EMPTY = Object.fromEntries(INPUTS.map(({ name }) => [name, '']));

/** Only reviewed terms and licensed prices are filled in; the rest stays empty for the user. */
function fromTerms(terms) {
  const values = Object.fromEntries((terms?.fields ?? []).map((field) => [field.field, String(field.value)]));
  const text = (value) => (value === null || value === undefined ? '' : String(value));
  return {
    ...EMPTY,
    cash: text(values.CASH_PER_SHARE ?? terms?.deal?.cash),
    ratio: text(values.EXCHANGE_RATIO ?? terms?.deal?.exchangeRatio),
    breakPrice: text(values.UNAFFECTED_PRICE),
    price: text(terms?.deal?.price),
    days: terms?.deal?.days > 0 ? text(terms.deal.days) : '',
  };
}

/** Empty is null; anything else that is not a usable number is NaN, so it is not mistaken for "not entered". */
const toNumber = (text) => {
  if (text.trim() === '') return null;
  const value = Number(text);
  return Number.isFinite(value) && value >= 0 ? value : NaN;
};
const formatPrice = (value) => (value === null ? '—' : value.toFixed(2));

function Calculator({ eventId }) {
  const { paid, scope } = useSession();
  const event = useQuery(eventId ? `/api/events/${encodeURIComponent(eventId)}` : null, { scope }).data;
  const [form, setForm] = useState(EMPTY);
  useEffect(() => setForm(fromTerms(event?.terms)), [event?.id]);
  const result = dealMetrics(Object.fromEntries(Object.entries(form).map(([name, text]) => [name, toNumber(text)])));
  const rows = [
    ['每股对价', formatPrice(result.offer)],
    ['剩余价差', formatPrice(result.spread)],
    ['毛收益率', formatPercent(result.gross ?? NaN)],
    ['年化（单利，365 天）', formatPercent(result.annualized ?? NaN)],
    ['失败时亏损', formatPercent(result.downside ?? NaN), true],
    ['盈亏平衡完成概率', result.breakEven === null ? '—' : `${(result.breakEven * 100).toFixed(1)}%`, true],
    ['期望收益率', formatPercent(result.expected ?? NaN), true],
  ];

  return (
    <section className="card overflow-hidden">
      <header className="flex items-center justify-between border-b border-line py-1.5 pl-4 pr-2">
        <h2 className="font-semibold">并购套利计算器</h2>
        <button type="button" className="btn btn-text" onClick={() => setForm(EMPTY)}>清空</button>
      </header>
      {event && (
        <p className="border-b border-line bg-accent-soft px-4 py-2">
          {displayTicker(event.ticker)} {event.companyName}：
          <a className="font-medium text-accent hover:underline" href={event.sourceUrl} target="_blank" rel="noreferrer">打开原文核对条款</a>
        </p>
      )}
      <div className="grid lg:grid-cols-2">
        <div className="grid grid-cols-2 content-start gap-x-3 gap-y-4 p-4">
          {INPUTS.map(({ name, label, hint }) => (
            <Field key={name} label={label} hint={hint}>
              <input
                id={`deal-${name}`}
                className="field tabular-nums"
                type="number"
                inputMode="decimal"
                min="0"
                max={name === 'probability' ? 100 : undefined}
                step="any"
                value={form[name]}
                onChange={(change) => setForm({ ...form, [name]: change.target.value })}
              />
            </Field>
          ))}
        </div>
        <div className="border-t border-line bg-sunken p-4 lg:border-l lg:border-t-0">
          {result.missing && <div className="mb-2"><Notice>暂不可计算：请填写{result.missing}。</Notice></div>}
          <dl>
            {rows.map(([label, value, premium]) => (
              <div key={label} className="flex items-baseline justify-between gap-4 border-b border-line py-2 last:border-b-0">
                <dt>{label}</dt>
                <dd className="text-lg font-semibold tabular-nums">
                  {premium && !paid ? <a className="text-sm font-medium text-accent hover:underline" href={routeTo('plans', { from: 'calculator' })}>Pro</a> : value}
                </dd>
              </div>
            ))}
          </dl>
          <p className="mt-3 text-xs text-muted">{event?.terms?.fields.length || event?.terms?.deal ? '已填入复核过的条款，其余由你填写。' : '数字全部由你填写。'}未计算手续费、税、融券成本、股息和汇率。<MethodLink to="spread">价差和年化怎么算</MethodLink>，<MethodLink to="break-even">盈亏平衡和期望收益怎么算</MethodLink></p>
        </div>
      </div>
    </section>
  );
}

function Checklists() {
  const templates = useQuery('/api/templates');
  return (
    <QueryState query={templates}>
      <div className="grid gap-4 md:grid-cols-3">
        {templates.data?.items.map((item) => (
          <section key={item.id} className="card p-4">
            <h3 className="font-semibold">{item.title}</h3>
            <p className="mt-1 text-muted">{item.description}</p>
            <dl className="mt-3 space-y-2">
              <div><dt className="font-medium">先确认</dt><dd>{item.entryCondition}</dd></div>
              <div><dt className="font-medium">失效信号</dt><dd>{item.invalidation}</dd></div>
              <div><dt className="font-medium">主要风险</dt><dd>{item.riskPoint}</dd></div>
            </dl>
            <div className="mt-3 flex gap-1.5">{item.markets.map((market) => <Tag key={market.code}>{market.label}</Tag>)}</div>
          </section>
        ))}
      </div>
    </QueryState>
  );
}

const TABS = [
  { code: 'calculator', label: '套利计算器' },
  { code: 'deals', label: '进行中的交易' },
  { code: 'performance', label: '历史表现' },
  { code: 'checklists', label: '研究清单' },
];

export default function ToolsPage({ params, go }) {
  const tab = TABS.some((item) => item.code === params.tab) ? params.tab : 'calculator';
  return (
    <>
      <PageTitle title="工具">计算交易价差，查看同类公告的历史表现，按清单核对条款。</PageTitle>
      <div className="card mb-4"><Tabs label="工具" items={TABS} value={tab} onChange={(code) => go('tools', { tab: code })} /></div>
      {tab === 'calculator' && <Calculator eventId={params.event} />}
      {tab === 'deals' && <Deals />}
      {tab === 'performance' && <Performance />}
      {tab === 'checklists' && <Checklists />}
    </>
  );
}
