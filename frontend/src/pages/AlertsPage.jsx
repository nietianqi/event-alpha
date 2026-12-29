import { useState } from 'react';
import EmailSettings from '../components/EmailSettings';
import EventDialog from '../components/EventDialog';
import { displayTicker } from '../components/EventRow';
import { Dialog, Empty, Field, Notice, PageTitle, QueryState, ScoreBadge, Select, Tabs, Tag } from '../components/ui';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { formatAgo } from '../lib/format';
import { api } from '../services/api';

const PAGE_SIZE = 30;

function Inbox({ go, params, onChange }) {
  const { scope } = useSession();
  const page = Math.max(1, Number.parseInt(params.page, 10) || 1);
  const query = useQuery(`/api/v1/notifications?limit=${PAGE_SIZE}&offset=${(page - 1) * PAGE_SIZE}`, { scope, refreshMs: 60000 });
  const act = async (action) => {
    await action.catch(() => {});
    query.reload();
    onChange();
  };
  const open = (item) => {
    go('alerts', { ...params, id: item.eventId });
    if (!item.read) act(api.markRead(item.id));
  };

  return (
    <QueryState query={query}>
      {query.data?.items.length === 0 ? (
        <Empty title="还没有提醒">新公告命中你的规则或自选股票后，会出现在这里。</Empty>
      ) : (
        <>
          <div className="flex items-center justify-between border-b border-line py-1 pl-4 pr-2">
            <span className="text-muted">{query.data?.unreadCount} 条未读</span>
            <button type="button" className="btn btn-text" disabled={!query.data?.unreadCount} onClick={() => act(api.markAllRead())}>全部标为已读</button>
          </div>
          {query.data?.items.map((item) => (
            <button key={item.id} type="button" onClick={() => open(item)} className="grid w-full grid-cols-[0.5rem_auto_minmax(0,1fr)_auto] items-start gap-x-3 border-b border-line px-3 py-2.5 text-left last:border-b-0 hover:bg-sunken focus-visible:-outline-offset-2 sm:px-4">
              <span className={`mt-2 h-2 w-2 rounded-full ${item.read ? '' : 'bg-accent'}`} role="img" aria-label={item.read ? '已读' : '未读'} />
              <ScoreBadge score={{ total: item.score, rating: item.rating, actionLabel: item.eventLabel }} />
              <span className="min-w-0">
                <span className={`block truncate ${item.read ? '' : 'font-semibold'}`}>{displayTicker(item.ticker)} {item.companyName}</span>
                <span className="block truncate text-muted">{item.title}</span>
                {item.kind === 'deal' && (
                  <span className="mt-1 block whitespace-pre-line break-words border-l-2 border-accent pl-2">
                    <b className="font-semibold">{item.eventLabel}</b>{'\n'}{item.details.join('\n')}
                  </span>
                )}
                <span className="mt-1 flex flex-wrap gap-1.5">{item.reasons.map((reason) => <Tag key={reason}>{reason}</Tag>)}</span>
              </span>
              <span className="whitespace-nowrap text-xs text-muted">{formatAgo(item.triggeredAt)}</span>
            </button>
          ))}
          {(page > 1 || query.data?.hasNext) && (
            <div className="flex justify-center gap-3 border-t border-line p-3">
              <button type="button" className="btn" disabled={page <= 1} onClick={() => go('alerts', { ...params, page: page - 1 })}>上一页</button>
              <button type="button" className="btn" disabled={!query.data?.hasNext} onClick={() => go('alerts', { ...params, page: page + 1 })}>下一页</button>
            </div>
          )}
        </>
      )}
    </QueryState>
  );
}

/** Saves or deletes, then shows the list that the server returned. */
function useRuleAction(query, onChange) {
  const [state, setState] = useState({ busy: false, error: null });
  const run = async (action) => {
    setState({ busy: true, error: null });
    try {
      query.setData(await action());
      setState({ busy: false, error: null });
      onChange();
      return true;
    } catch (error) {
      setState({ busy: false, error: error.message });
      return false;
    }
  };
  return { ...state, run };
}

function RuleControls({ item, busy, onToggle, onEdit, onDelete }) {
  return (
    <div className="flex items-center gap-1">
      {item.overLimit && <Tag tone="warm">超出套餐，已暂停</Tag>}
      <label className="flex min-h-[44px] cursor-pointer items-center gap-1.5 px-1 sm:min-h-[36px]">
        <input type="checkbox" className="h-4 w-4 accent-accent" checked={item.enabled} disabled={busy} onChange={onToggle} />启用
      </label>
      {onEdit && <button type="button" className="btn btn-text" onClick={onEdit}>编辑</button>}
      <button type="button" className="btn btn-text text-danger" disabled={busy} onClick={onDelete}>删除</button>
    </div>
  );
}

function RuleForm({ rule, facets, action, onClose }) {
  const [form, setForm] = useState(rule);
  const set = (name) => (event) => setForm({ ...form, [name]: event.target.value });
  const submit = async (event) => {
    event.preventDefault();
    if (await action.run(() => api.saveAlert({ ...form, threshold: Number(form.threshold) }))) onClose();
  };
  return (
    <Dialog title={rule.id ? '编辑提醒规则' : '新建提醒规则'} onClose={onClose}>
      <form className="space-y-4 p-4" onSubmit={submit}>
        <Field label="市场"><Select id="rule-market" options={facets?.markets ?? []} value={form.market} onChange={set('market')} /></Field>
        <Field label="类型"><Select id="rule-category" options={facets?.categories ?? []} value={form.category} onChange={set('category')} /></Field>
        <Field label="关键词（可不填）" hint="匹配代码、公司名、标题和要点">
          <input id="rule-keyword" className="field" maxLength={60} value={form.keyword} onChange={set('keyword')} />
        </Field>
        <Field label={`优先级不低于 ${form.threshold} 分`} hint="样本中约 6% 到 10% 的公告达到 70 分">
          <input id="rule-threshold" className="h-11 w-full accent-accent" type="range" min="0" max="100" step="5" value={form.threshold} onChange={set('threshold')} />
        </Field>
        {action.error && <Notice tone="danger">{action.error}</Notice>}
        <button type="submit" className="btn btn-primary w-full" disabled={action.busy}>保存</button>
      </form>
    </Dialog>
  );
}

function Rules({ query, facets, onChange, defaultThreshold }) {
  const action = useRuleAction(query, onChange);
  const [editing, setEditing] = useState(null);
  const label = (options, code) => options?.find((option) => option.code === code)?.label ?? code;
  const create = () => setEditing({ market: 'ALL', category: 'ALL', keyword: '', threshold: defaultThreshold, enabled: true });

  return (
    <>
      <div className="flex items-center justify-between border-b border-line py-2 pl-4 pr-3">
        <span className="text-muted">新公告同时满足一条规则的全部条件时提醒。</span>
        <button type="button" className="btn btn-primary" onClick={create}>新建规则</button>
      </div>
      {action.error && !editing && <div className="p-3"><Notice tone="danger">{action.error}</Notice></div>}
      <QueryState query={query}>
        {query.data?.items.length === 0 && <Empty title="还没有提醒规则">例如：美国市场、并购 / 要约、优先级不低于 70 分。</Empty>}
        <ul>
          {query.data?.items.map((rule) => (
            <li key={rule.id} className="flex flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-2 last:border-b-0">
              <span className="min-w-0">
                <span className="font-medium">{label(facets?.markets, rule.market)} · {label(facets?.categories, rule.category)}</span>
                <span className="block text-muted">优先级 ≥ {rule.threshold}{rule.keyword && ` · 包含“${rule.keyword}”`}</span>
              </span>
              <RuleControls
                item={rule}
                busy={action.busy}
                onToggle={() => action.run(() => api.saveAlert({ ...rule, enabled: !rule.enabled }))}
                onEdit={() => setEditing(rule)}
                onDelete={() => action.run(() => api.deleteAlert(rule.id))}
              />
            </li>
          ))}
        </ul>
      </QueryState>
      {editing && <RuleForm rule={editing} facets={facets} action={action} onClose={() => setEditing(null)} />}
    </>
  );
}

function Watchlist({ query, facets, onChange, openEvent }) {
  const action = useRuleAction(query, onChange);
  const [form, setForm] = useState({ market: 'US', ticker: '' });
  const markets = facets?.markets.filter((market) => market.code !== 'ALL') ?? [];
  const add = async (event) => {
    event.preventDefault();
    if (await action.run(() => api.saveWatch(form))) setForm({ ...form, ticker: '' });
  };

  return (
    <>
      <form className="grid grid-cols-[7rem_minmax(0,1fr)_auto] items-end gap-2 border-b border-line p-3 sm:max-w-lg" onSubmit={add}>
        <Field label="市场"><Select id="watch-market" options={markets} value={form.market} onChange={(event) => setForm({ ...form, market: event.target.value })} /></Field>
        <Field label="股票代码"><input id="watch-ticker" className="field" required maxLength={16} placeholder="AAPL、7203、300750" value={form.ticker} onChange={(event) => setForm({ ...form, ticker: event.target.value })} /></Field>
        <button type="submit" className="btn btn-primary" disabled={action.busy}>添加</button>
      </form>
      {action.error && <div className="p-3"><Notice tone="danger">{action.error}</Notice></div>}
      <QueryState query={query}>
        {query.data?.items.length === 0 && <Empty title="还没有自选股票">添加后，这只股票的每条新公告都会提醒你。Pro 还会收到它的交易提价、延期和终止提醒。</Empty>}
        <ul>
          {query.data?.items.map((item) => (
            <li key={item.id} className="flex flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-2 last:border-b-0">
              <div className="min-w-0 flex-1 basis-60">
                <p className="truncate"><b className="font-semibold">{item.ticker}</b> {item.companyName || item.latestEvent?.companyName}</p>
                {item.latestEvent ? (
                  <button type="button" className="block max-w-full truncate text-left text-accent hover:underline" onClick={() => openEvent(item.latestEvent.id)}>
                    {formatAgo(item.latestEvent.publishedAt)}：{item.latestEvent.eventType}
                  </button>
                ) : <p className="text-muted">库中还没有这只股票的公告</p>}
              </div>
              <RuleControls
                item={item}
                busy={action.busy}
                onToggle={() => action.run(() => api.saveWatch({ ...item, enabled: !item.enabled }))}
                onDelete={() => action.run(() => api.deleteWatch(item.id))}
              />
            </li>
          ))}
        </ul>
      </QueryState>
    </>
  );
}

export default function AlertsPage({ params, go, onNotificationsChange }) {
  const { user, paid, scope, openAuth } = useSession();
  const dashboard = useQuery('/api/dashboard', { scope });
  const rules = useQuery(user ? '/api/v1/alerts/rules' : null, { scope });
  const watchlist = useQuery(user ? '/api/v1/watchlist/rules' : null, { scope });
  const tab = ['rules', 'watchlist', 'email'].includes(params.tab) ? params.tab : 'inbox';
  const facets = dashboard.data?.facets;
  const usage = rules.data;
  const used = usage && watchlist.data ? rules.data.items.length + watchlist.data.items.length : null;

  if (!user) {
    return (
      <>
        <PageTitle title="提醒">按规则或自选股票跟踪新公告。</PageTitle>
        <div className="card">
          <Empty title="登录后使用提醒">
            <p>规则、自选和提醒记录只有你自己能看到。</p>
            <div className="mt-4 flex justify-center gap-2">
              <button type="button" className="btn btn-primary" onClick={() => openAuth('login')}>登录</button>
              <button type="button" className="btn" onClick={() => openAuth('register')}>注册</button>
            </div>
          </Empty>
        </div>
      </>
    );
  }

  const openEvent = (id) => go('alerts', { ...params, id });
  return (
    <>
      <PageTitle title="提醒" actions={used !== null && (
        <span className="text-muted">
          规则和自选已用 <b className="font-semibold tabular-nums text-ink">{used} / {usage.limit}</b>
          {!paid && <a className="ml-2 font-medium text-accent hover:underline" href={routeTo('plans', { from: 'rules' })}>提高上限</a>}
        </span>
      )}
      >
        按规则或自选股票跟踪新公告，可以在网站内查看，也可以发到邮箱。
      </PageTitle>
      <section className="card overflow-hidden">
        <Tabs
          label="提醒"
          value={tab}
          onChange={(code) => go('alerts', code === 'inbox' ? {} : { tab: code })}
          items={[
            { code: 'inbox', label: '提醒记录' },
            { code: 'rules', label: '规则', count: rules.data?.items.length },
            { code: 'watchlist', label: '自选股票', count: watchlist.data?.items.length },
            { code: 'email', label: '邮件' },
          ]}
        />
        {tab === 'inbox' && <Inbox go={go} params={params} onChange={onNotificationsChange} />}
        {tab === 'rules' && <Rules query={rules} facets={facets} defaultThreshold={dashboard.data?.defaultAlertThreshold ?? 70} onChange={onNotificationsChange} />}
        {tab === 'email' && <EmailSettings />}
        {tab === 'watchlist' && <Watchlist query={watchlist} facets={facets} onChange={onNotificationsChange} openEvent={openEvent} />}
      </section>
      <EventDialog id={params.id} onClose={() => go('alerts', { ...params, id: undefined })} />
    </>
  );
}
