import EventDialog from '../components/EventDialog';
import EventRow, { displayTicker } from '../components/EventRow';
import { Empty, MethodLink, PageTitle, QueryState, Tag } from '../components/ui';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';

const WEEKDAYS = ['一', '二', '三', '四', '五', '六', '日'];
const pad = (value) => String(value).padStart(2, '0');
const toMonth = (date) => `${date.getFullYear()}-${pad(date.getMonth() + 1)}`;
const shiftMonth = (month, step) => {
  const [year, index] = month.split('-').map(Number);
  return toMonth(new Date(year, index - 1 + step, 1));
};

const SCOPES = [['', '全部市场'], ['US', '美国'], ['JP', '日本'], ['CN', '中国']];

function Deadline({ item, showDate, onOpen }) {
  return (
    <button type="button" onClick={() => onOpen(item.eventId)} className="flex w-full flex-wrap items-center gap-x-3 gap-y-1 border-b border-line px-4 py-2.5 text-left last:border-b-0 hover:bg-sunken focus-visible:-outline-offset-2">
      {showDate && <span className="tabular-nums font-medium">{item.date}</span>}
      <Tag tone="accent">{item.label}</Tag>
      <span className="min-w-0 flex-1 basis-40 truncate font-medium">{displayTicker(item.ticker)} {item.companyName}</span>
      <span className="text-xs text-muted">{item.statusLabel}{item.watched && ' · 自选'}</span>
    </button>
  );
}

/** Dates ahead in reviewed deals, whatever month is shown. */
function Upcoming({ items, onHold, filtered, onOpen }) {
  return (
    <section className="card mb-4 overflow-hidden">
      <h2 className="border-b border-line px-4 py-3 font-semibold">接下来的交易日期 <span className="tabular-nums text-muted">{items.length}</span></h2>
      {items.length === 0
        ? <p className="px-4 py-6 text-center text-muted">{filtered ? '当前筛选下没有未来日期。' : '还没有未来日期。并购条款经人工复核后会出现在这里。'}</p>
        : <div className="max-h-80 overflow-y-auto">{items.map((item) => <Deadline key={`${item.dealId}-${item.field}`} item={item} showDate onOpen={onOpen} />)}</div>}
      <p className="border-t border-line px-4 py-2.5 text-xs text-muted">
        日期来自已复核的条款，可能延期。{onHold > 0 && `另有 ${onHold} 笔交易正在重新核对，日期暂不显示。`} <MethodLink to="terms">条款怎么复核</MethodLink>
      </p>
    </section>
  );
}

export default function CalendarPage({ params, go }) {
  const { scope, user, openAuth } = useSession();
  const now = new Date();
  const thisMonth = toMonth(now);
  const month = /^\d{4}-(0[1-9]|1[0-2])$/.test(params.month ?? '') ? params.month : thisMonth;
  const query = useQuery(`/api/calendar?month=${month}`, { scope });
  const data = query.data?.month === month ? query.data : null;
  const days = Object.fromEntries((data?.days ?? []).map((day) => [day.date, day]));
  const [year, index] = month.split('-').map(Number);
  const offset = (new Date(year, index - 1, 1).getDay() + 6) % 7;
  const length = new Date(year, index, 0).getDate();
  const today = `${thisMonth}-${pad(now.getDate())}`;
  const market = SCOPES.some(([code]) => code === params.market) ? params.market : '';
  const watchedOnly = Boolean(user) && params.watched === '1';
  const filters = { market: market || undefined, watched: watchedOnly ? '1' : undefined };
  const open = (next, options) => go('calendar', { ...filters, ...next }, options);
  const deadlines = (data?.deadlines.items ?? []).filter((item) => (!market || item.market === market) && (!watchedOnly || item.watched));
  const due = {};
  deadlines.forEach((item) => (due[item.date] ??= []).push(item));
  const latest = data?.days.at(-1)?.date ?? deadlines.find((item) => item.date.startsWith(month))?.date;
  const selected = params.day?.startsWith(month) ? params.day : latest;
  const busiest = Math.max(1, ...Object.values(days).map((day) => day.total));
  const detail = days[selected];

  return (
    <>
      <PageTitle
        title="公告日历"
        actions={(
          <>
            <button type="button" className="btn" onClick={() => open({ month: shiftMonth(month, -1) })}>上个月</button>
            <button type="button" className="btn" disabled={month === thisMonth} onClick={() => open({})}>本月</button>
            <button type="button" className="btn" onClick={() => open({ month: shiftMonth(month, 1) })}>下个月</button>
          </>
        )}
      >
        公告按发布日统计（各市场当地时间）。交易的要约截止日、预计完成日和最终期限标在当天，股东会日期还没有收录。
      </PageTitle>
      <div className="mb-3 flex flex-wrap items-center gap-2" role="group" aria-label="筛选交易日期">
        <span className="text-muted">交易日期</span>
        {SCOPES.map(([code, label]) => (
          <button key={code} type="button" className={`btn ${market === code ? 'btn-primary' : ''}`} aria-pressed={market === code} onClick={() => open({ month, market: code || undefined }, { replace: true })}>{label}</button>
        ))}
        <button type="button" className={`btn ${watchedOnly ? 'btn-primary' : ''}`} aria-pressed={watchedOnly} onClick={() => (user ? open({ month, watched: watchedOnly ? undefined : '1' }, { replace: true }) : openAuth('login'))}>只看自选</button>
      </div>
      <QueryState query={{ ...query, data }}>
        <Upcoming
          items={deadlines.filter((item) => item.date >= today)}
          onHold={data?.deadlines.onHold ?? 0}
          filtered={Boolean(market) || watchedOnly}
          onOpen={(id) => open({ month, day: selected, id })}
        />
        <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_minmax(0,1fr)]">
          <section className="card overflow-hidden">
            <h2 className="border-b border-line px-4 py-3 font-semibold">{year} 年 {index} 月</h2>
            <div className="grid grid-cols-7 bg-sunken text-center text-xs text-muted">
              {WEEKDAYS.map((name) => <span key={name} className="py-1.5">{name}</span>)}
            </div>
            <div className="grid grid-cols-7 gap-px border-t border-line bg-line">
              {Array.from({ length: offset }, (_, blank) => <span key={`b${blank}`} className="bg-panel" />)}
              {Array.from({ length }, (_, number) => {
                const date = `${month}-${pad(number + 1)}`;
                const day = days[date];
                const dates = due[date];
                return (
                  <button
                    key={date}
                    type="button"
                    disabled={!day && !dates}
                    aria-pressed={date === selected}
                    aria-label={`${index} 月 ${number + 1} 日，${day ? `${day.total} 条公告，${day.highPriority} 条重点` : '没有公告'}${dates ? `，${dates.length} 个交易日期` : ''}`}
                    onClick={() => open({ month, day: date }, { replace: true })}
                    className={`flex h-16 flex-col items-start justify-between bg-panel p-1.5 text-left focus-visible:-outline-offset-2 sm:h-20 sm:p-2 ${day || dates ? 'hover:bg-sunken' : ''} ${date === selected ? 'ring-2 ring-inset ring-accent' : ''}`}
                  >
                    <span className={`tabular-nums ${date === today ? 'rounded bg-accent px-1 text-on-accent' : day || dates ? '' : 'text-muted'}`}>{number + 1}</span>
                    {dates && <span className="max-w-full truncate rounded bg-warm px-1 text-xs text-on-warm">{dates.length}<span className="hidden sm:inline"> 个日期</span></span>}
                    {day && (
                      <span className="w-full">
                        <span className="flex flex-wrap items-baseline gap-x-1.5 tabular-nums">
                          <b className="font-semibold">{day.total}</b>
                          {day.highPriority > 0 && <span className="text-xs text-danger">{day.highPriority}<span className="hidden sm:inline"> 重点</span></span>}
                        </span>
                        <span className="mt-0.5 block h-1 rounded bg-accent" style={{ width: `${Math.max(6, (day.total / busiest) * 100)}%` }} />
                      </span>
                    )}
                  </button>
                );
              })}
              {Array.from({ length: (7 - ((offset + length) % 7)) % 7 }, (_, blank) => <span key={`e${blank}`} className="bg-panel" />)}
            </div>
          </section>
          <section className="card overflow-hidden">
            {due[selected] && (
              <div className="border-b border-line">
                <h2 className="px-4 py-3 font-semibold">{Number(selected.slice(8))} 日的交易日期</h2>
                {due[selected].map((item) => <Deadline key={`${item.dealId}-${item.field}`} item={item} onOpen={(id) => open({ month, day: selected, id })} />)}
              </div>
            )}
            {detail ? (
              <>
                <header className="flex items-center justify-between border-b border-line py-1.5 pl-4 pr-2">
                  <h2 className="font-semibold">{Number(selected.slice(8))} 日重点 <span className="font-normal text-muted">共 {detail.total} 条</span></h2>
                  <a className="btn btn-text" href={routeTo('events', { dateFrom: selected, dateTo: selected })}>查看当天全部</a>
                </header>
                {detail.items.map((event) => <EventRow key={event.id} event={event} onOpen={(id) => open({ month, day: selected, id })} />)}
              </>
            ) : !due[selected] && <Empty title="这个月没有公告">换一个月份，或等数据源采集到新公告。</Empty>}
          </section>
        </div>
      </QueryState>
      <EventDialog id={params.id} onClose={() => open({ month, day: selected })} />
    </>
  );
}
