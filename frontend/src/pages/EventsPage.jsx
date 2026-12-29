import { Fragment, useEffect, useRef, useState } from 'react';
import EventDetail from '../components/EventDetail';
import EventDialog from '../components/EventDialog';
import EventRow from '../components/EventRow';
import { Empty, Field, Notice, PageTitle, QueryState, Select } from '../components/ui';
import { useMediaQuery } from '../hooks/useMediaQuery';
import { useQuery } from '../hooks/useQuery';
import { useSession } from '../hooks/useSession';
import { formatDay } from '../lib/format';
import { api, queryString } from '../services/api';

const PAGE_SIZE = 50;
const FILTERS = ['market', 'category', 'rating', 'query', 'dateFrom', 'dateTo'];
const SORTS = [{ code: 'time', label: '最新发布' }, { code: 'score', label: '优先级最高' }];

/** Applies the text after a pause in typing, so one search does not become many requests. */
function SearchBox({ value, onChange }) {
  const [text, setText] = useState(value);
  const applied = useRef(value);

  useEffect(() => {
    if (value !== applied.current) {
      applied.current = value;
      setText(value);
    }
  }, [value]);
  useEffect(() => {
    if (text.trim() === applied.current) return undefined;
    const timer = setTimeout(() => {
      applied.current = text.trim();
      onChange(applied.current);
    }, 350);
    return () => clearTimeout(timer);
  }, [text, onChange]);

  return (
    <input id="event-search" type="search" aria-label="搜索" className="field" placeholder="代码、公司或标题" value={text} onChange={(event) => setText(event.target.value)} />
  );
}

function groupByDay(items) {
  const groups = [];
  for (const item of items) {
    const label = formatDay(item.publishedAt);
    if (groups.at(-1)?.label !== label) groups.push({ label, items: [] });
    groups.at(-1).items.push(item);
  }
  return groups;
}

export default function EventsPage({ params, go }) {
  const { paid, scope } = useSession();
  const wide = useMediaQuery('(min-width: 1100px)');
  const facets = useQuery('/api/dashboard', { scope }).data?.facets;
  const [showFilters, setShowFilters] = useState(false);
  const [exportState, setExportState] = useState({ busy: false, error: null });

  const filters = Object.fromEntries(FILTERS.map((name) => [name, params[name] ?? '']));
  const sortBy = params.sort === 'score' ? 'score' : 'time';
  const page = Math.max(1, Number.parseInt(params.page, 10) || 1);
  const listPath = `/api/events${queryString({ ...filters, sortBy, limit: PAGE_SIZE, offset: (page - 1) * PAGE_SIZE })}`;
  const query = useQuery(listPath, { scope });
  const items = query.data?.items ?? [];
  const total = query.data?.total ?? 0;
  const pages = Math.max(1, Math.ceil(total / PAGE_SIZE));

  // New events are announced, not inserted, so the list does not move while someone is reading it.
  const latest = useQuery(`/api/events${queryString({ ...filters, limit: 1 })}`, { scope, refreshMs: 60000 });
  const arrived = query.data && latest.data && !query.loading ? latest.data.total - total : 0;

  const change = (changes) => go('events', { ...params, page: undefined, id: undefined, ...changes }, { replace: true });
  const changeRef = useRef(change);
  changeRef.current = change;
  const onSearch = useRef((text) => changeRef.current({ query: text })).current;

  const selected = params.id ?? (wide ? items[0]?.id : undefined);
  const open = (id) => go('events', { ...params, id }, { replace: wide });
  const activeFilters = FILTERS.filter((name) => name !== 'query' && filters[name]).length;

  const exportCsv = async () => {
    setExportState({ busy: true, error: null });
    try {
      await api.exportEvents({ ...filters, sortBy });
      setExportState({ busy: false, error: null });
    } catch (error) {
      setExportState({ busy: false, error: error.message });
    }
  };

  return (
    <>
      <PageTitle
        title="事件"
        actions={paid
          ? <button type="button" className="btn" disabled={exportState.busy} onClick={exportCsv}>{exportState.busy ? '正在导出…' : '导出 CSV'}</button>
          : <button type="button" className="btn" onClick={() => go('plans', { from: 'export' })}>导出 CSV（Pro）</button>}
      >
        {query.data && `共 ${total} 条`}
        {query.data?.delayMinutes > 0 && `，免费版延迟 ${query.data.delayMinutes} 分钟`}
      </PageTitle>
      {exportState.error && <div className="mb-3"><Notice tone="danger">{exportState.error}</Notice></div>}

      <div className="card mb-4 p-3">
        <div className="flex gap-2 md:hidden">
          <SearchBox value={filters.query} onChange={onSearch} />
          <button type="button" className="btn" aria-expanded={showFilters} onClick={() => setShowFilters(!showFilters)}>
            筛选{activeFilters > 0 && ` ${activeFilters}`}
          </button>
        </div>
        <div className={`${showFilters ? 'mt-3 grid' : 'hidden'} grid-cols-2 items-end gap-3 md:mt-0 md:grid md:grid-cols-4 xl:grid-cols-[minmax(0,1.6fr)_repeat(6,minmax(0,1fr))_auto]`}>
          <div className="hidden md:block"><Field label="搜索"><SearchBox value={filters.query} onChange={onSearch} /></Field></div>
          <Field label="市场"><Select id="filter-market" options={facets?.markets ?? []} value={filters.market || 'ALL'} onChange={(event) => change({ market: event.target.value })} /></Field>
          <Field label="类型"><Select id="filter-category" options={facets?.categories ?? []} value={filters.category || 'ALL'} onChange={(event) => change({ category: event.target.value })} /></Field>
          <Field label="优先级"><Select id="filter-rating" options={facets?.ratings ?? []} value={filters.rating || 'ALL'} onChange={(event) => change({ rating: event.target.value })} /></Field>
          <Field label="从"><input id="filter-from" type="date" className="field" value={filters.dateFrom} max={filters.dateTo || undefined} onChange={(event) => change({ dateFrom: event.target.value })} /></Field>
          <Field label="到"><input id="filter-to" type="date" className="field" value={filters.dateTo} min={filters.dateFrom || undefined} onChange={(event) => change({ dateTo: event.target.value })} /></Field>
          <Field label="排序"><Select id="filter-sort" options={SORTS} value={sortBy} onChange={(event) => change({ sort: event.target.value })} /></Field>
          <button type="button" className="btn btn-text" disabled={!activeFilters && !filters.query} onClick={() => go('events', {}, { replace: true })}>清除</button>
        </div>
      </div>

      <div className={wide ? 'grid grid-cols-[minmax(0,1fr)_minmax(380px,460px)] items-start gap-4' : ''}>
        <section className="card min-w-0 overflow-hidden" aria-label="事件列表">
          {arrived > 0 && (
            <button type="button" className="w-full border-b border-line bg-accent-soft py-2 font-medium text-accent" onClick={() => (page > 1 ? change({}) : query.reload())}>
              有 {arrived} 条新事件，点击刷新
            </button>
          )}
          <QueryState query={query}>
            {items.length === 0 && (
              <Empty title="没有符合条件的事件">可以放宽日期或优先级，或清除全部筛选。</Empty>
            )}
            {sortBy === 'time'
              ? groupByDay(items).map((group) => (
                <Fragment key={group.label}>
                  <h2 className="border-b border-line bg-sunken px-4 py-1.5 text-[13px] font-semibold">{group.label}</h2>
                  {group.items.map((event) => <EventRow key={event.id} event={event} active={wide && event.id === selected} onOpen={open} />)}
                </Fragment>
              ))
              : items.map((event) => <EventRow key={event.id} event={event} showDate active={wide && event.id === selected} onOpen={open} />)}
            {pages > 1 && (
              <nav aria-label="分页" className="flex items-center justify-center gap-3 border-t border-line p-3">
                <button type="button" className="btn" disabled={page <= 1} onClick={() => change({ page: page - 1 })}>上一页</button>
                <span className="tabular-nums">{page} / {pages}</span>
                <button type="button" className="btn" disabled={page >= pages} onClick={() => change({ page: page + 1 })}>下一页</button>
              </nav>
            )}
          </QueryState>
        </section>
        {wide && selected && (
          <aside className="card sticky top-[72px] max-h-[calc(100dvh-88px)] overflow-y-auto" aria-label="事件详情">
            <EventDetail id={selected} />
          </aside>
        )}
      </div>
      {!wide && <EventDialog id={params.id} onClose={() => go('events', { ...params, id: undefined }, { replace: true })} />}
    </>
  );
}
