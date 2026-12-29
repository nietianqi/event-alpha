import EventDialog from '../components/EventDialog';
import EventRow from '../components/EventRow';
import SourceStatus from '../components/SourceStatus';
import { PageTitle, QueryState } from '../components/ui';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { formatAgo } from '../lib/format';

function Stats({ data }) {
  const cells = [
    { label: '全部市场', count: data.stats.last24h, high: data.stats.highPriority24h, href: routeTo('events') },
    ...data.marketCards.map((card) => ({
      label: card.label,
      count: card.last24h,
      high: card.highPriority24h,
      note: `最新 ${formatAgo(card.lastPublishedAt)}`,
      href: routeTo('events', { market: card.market }),
    })),
  ];
  return (
    <div className="card mb-4 grid grid-cols-2 overflow-hidden lg:grid-cols-4">
      {cells.map((cell) => (
        <a key={cell.label} href={cell.href} className="-mb-px -mr-px border-b border-r border-line px-4 py-3 hover:bg-sunken">
          <span className="flex items-baseline justify-between gap-2">
            <span className="font-medium">{cell.label}</span>
            <span className="truncate text-xs text-muted">{cell.note}</span>
          </span>
          <span className="mt-1 flex items-baseline gap-2">
            <span className="text-2xl font-semibold tabular-nums">{cell.count}</span>
            <span className="text-muted">其中 <b className="font-semibold tabular-nums text-ink">{cell.high}</b> 条重点</span>
          </span>
        </a>
      ))}
    </div>
  );
}

function Categories({ items }) {
  const max = Math.max(...items.map((item) => item.count), 1);
  return (
    <section className="card">
      <h2 className="border-b border-line px-4 py-3 font-semibold">类型分布</h2>
      {items.length === 0 && <p className="px-4 py-6 text-center text-muted">最近 24 小时没有事件</p>}
      <ul className="py-1.5">
        {items.map((item) => (
          <li key={item.code}>
            <a href={routeTo('events', { category: item.code })} className="grid grid-cols-[8.5rem_minmax(0,1fr)_2.5rem] items-center gap-3 px-4 py-1.5 hover:bg-sunken">
              <span className="truncate">{item.label}</span>
              <span className="h-2"><span className="block h-full rounded-r bg-accent" style={{ width: `${(item.count / max) * 100}%` }} /></span>
              <span className="text-right tabular-nums">{item.count}</span>
            </a>
          </li>
        ))}
      </ul>
    </section>
  );
}

export default function TodayPage({ params, go }) {
  const { scope } = useSession();
  const dashboard = useQuery('/api/dashboard', { scope, refreshMs: 60000 });
  const brief = useQuery('/api/brief', { scope, refreshMs: 60000 });
  const ingestion = useQuery('/api/v1/ingestion/status', { refreshMs: 60000 });
  const delay = dashboard.data?.delayMinutes;
  // Markets without news move to the end.
  const sections = [...(brief.data?.sections ?? [])].sort((left, right) => (right.total > 0) - (left.total > 0));
  const open = (id) => go('today', { id });

  return (
    <>
      <PageTitle title="今日重点">
        最近 24 小时的公告，按优先级排序。{delay > 0 && `免费版延迟 ${delay} 分钟。`}
      </PageTitle>
      {dashboard.data && <Stats data={dashboard.data} />}
      <div className="grid items-start gap-4 lg:grid-cols-[minmax(0,1fr)_340px]">
        <div className="min-w-0 space-y-4">
          <QueryState query={brief}>
            {sections.map((section) => (
              <section key={section.market} className="card overflow-hidden">
                <header className="flex items-center justify-between border-b border-line py-1.5 pl-4 pr-2">
                  <h2 className="font-semibold">{section.label}</h2>
                  <a className="btn btn-text" href={routeTo('events', { market: section.market })}>查看全部</a>
                </header>
                {section.items.length === 0 && (
                  <p className="px-4 py-3 text-muted">最近 24 小时没有公告，可能是休市或数据源中断。</p>
                )}
                {section.items.map((event) => (
                  <EventRow key={event.id} event={event} onOpen={open} showMarket={false} />
                ))}
              </section>
            ))}
          </QueryState>
        </div>
        <aside className="min-w-0 space-y-4">
          {dashboard.data && <Categories items={dashboard.data.categoryBreakdown} />}
          <SourceStatus query={ingestion} />
        </aside>
      </div>
      <EventDialog id={params.id} onClose={() => go('today')} />
    </>
  );
}
