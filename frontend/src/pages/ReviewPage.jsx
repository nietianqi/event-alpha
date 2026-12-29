import { useMemo, useState } from 'react';
import { displayTicker } from '../components/EventRow';
import { formatProbability, quoteLink } from '../components/TermsSection';
import { Empty, Field, Notice, PageTitle, QueryState, Select, Tabs, Tag } from '../components/ui';
import { useQuery } from '../hooks/useQuery';
import { useSession } from '../hooks/useSession';
import { formatDateTime } from '../lib/format';
import { api, queryString } from '../services/api';

const REASONS = { extracted: '自动提取', manual: '需要手工录入', changed: '需要重新确认', overdue: '待确认结果', opened: '手动打开' };

const EMPTY_PROGRESS = { status: '', competing: false, removed: [], quote: '', effectiveDate: '', reason: '' };

/** What a filing says about the course of the deal. */
function ProgressForm({ item, data, value, onChange }) {
  const update = (changes) => onChange({ ...value, ...changes });
  const status = data.statuses.find((option) => option.code === value.status);
  const stages = item.stages.map((stage) => ({ ...stage, label: data.statuses.find((option) => option.code === stage.status)?.label }));
  return (
    <fieldset className="space-y-3 rounded-md border border-line p-3">
      <legend className="px-1 font-medium">交易状态</legend>
      {stages.map((stage) => (
        <label key={stage.quote} className="flex cursor-pointer items-start gap-2">
          <input type="radio" name={`${item.event.id}-stage`} className="mt-1 accent-accent" checked={value.quote === stage.quote && value.status === stage.status} onChange={() => update({ ...stage, label: undefined })} />
          <span className="min-w-0 break-words">
            <b className="font-semibold">{stage.label}</b>
            <span className="block text-xs text-muted">“{stage.quote}” <a className="text-accent hover:underline" href={quoteLink(stage)} target="_blank" rel="noreferrer">{stage.document}，第 {stage.offset} 字符</a></span>
          </span>
        </label>
      ))}
      <div className="grid gap-3 sm:grid-cols-3">
        <Field label="状态">
          <Select options={[{ code: '', label: item.deal ? `不变（${item.deal.statusLabel}）` : '已宣布' }, ...data.statuses]} value={value.status} onChange={(change) => update({ status: change.target.value })} />
        </Field>
        {status?.ended && <Field label={status.code === 'COMPLETED' ? '完成日期' : '终止日期'}><input type="date" className="field" value={value.effectiveDate} onChange={(change) => update({ effectiveDate: change.target.value })} /></Field>}
        {status?.code === 'TERMINATED' && <Field label="终止原因"><Select options={[{ code: '', label: '请选择' }, ...data.endReasons]} value={value.reason} onChange={(change) => update({ reason: change.target.value })} /></Field>}
      </div>
      <label className="flex items-center gap-2"><input type="checkbox" className="accent-accent" checked={value.competing} onChange={(change) => update({ competing: change.target.checked })} />公告提到其他买方的竞争报价</label>
      {item.deal && (
        <div>
          <p className="mb-1 text-[13px] font-medium">目前生效的条款（勾选表示不再适用；有新值请在下面填写）</p>
          {item.deal.fields.map((field) => (
            <label key={field.field} className="mr-4 inline-flex items-center gap-1.5">
              <input type="checkbox" className="accent-accent" checked={value.removed.includes(field.field)} onChange={(change) => update({ removed: change.target.checked ? [...value.removed, field.field] : value.removed.filter((code) => code !== field.field) })} />
              {field.label} <b className="font-semibold tabular-nums">{field.value}</b>
            </label>
          ))}
        </div>
      )}
      <Field label="状态的原文摘录" hint="改变状态、出现竞价或取消条款时必填"><input className="field" maxLength={1000} value={value.quote} onChange={(change) => update({ quote: change.target.value, document: '原文', url: null, offset: null })} /></Field>
    </fieldset>
  );
}

function TermForm({ item, data, busy, onDecide, onOpen }) {
  const { fields, kinds } = data;
  const { event } = item;
  const [kind, setKind] = useState(item.suggestedKind);
  const [values, setValues] = useState(() => {
    const initial = {};
    // A later filing of a known deal often repeats the old terms, so nothing is chosen for the reviewer.
    for (const candidate of [...item.current, ...(item.deal ? [] : item.candidates)]) initial[candidate.field] ??= candidate;
    return initial;
  });
  const [progress, setProgress] = useState({ ...EMPTY_PROGRESS, ...Object.fromEntries(Object.entries(item.progress ?? {}).filter(([, value]) => value !== null)) });
  const update = (code, changes) => setValues({ ...values, [code]: { field: code, value: '', quote: '', ...values[code], ...changes } });
  const chosen = fields.filter((field) => field.kind === kind && String(values[field.code]?.value ?? '') !== '').map((field) => values[field.code]);
  const progressed = kind === 'DEAL' && Boolean(progress.status || progress.competing || progress.removed.length);
  const send = (decision, extra) => onDecide({ eventId: event.id, reviewToken: item.reviewToken, decision, ...extra });

  return (
    <article className="card overflow-hidden">
      <header className="border-b border-line px-4 py-3">
        <div className="flex flex-wrap items-center gap-2">
          <h2 className="text-base font-semibold">{displayTicker(event.ticker)} {event.companyName}</h2>
          <Tag tone={item.reason === 'extracted' ? 'accent' : 'warm'}>{REASONS[item.reason]}</Tag>
        </div>
        <p className="mt-1 break-words">{event.eventType}</p>
        {item.followUps.length > 0 && (
          <div className="mt-2"><Notice>
            <p>这家公司之后还有 {item.followUps.length} 份可能影响条款的公告，请核对后再提交。如果某份公告改变了价格、日期或状态，请打开它并记录；提交这份公告即表示其他公告没有改变交易。</p>
            <ul className="mt-1 max-h-40 space-y-1 overflow-y-auto">
              {item.followUps.map((later) => (
                <li key={later.sourceUrl} className="break-words">
                  {formatDateTime(later.publishedAt)} <a className="font-medium text-accent hover:underline" href={later.sourceUrl} target="_blank" rel="noreferrer">{later.title}</a>
                  <span className="text-muted">（{later.label}{later.confirmed && '，已确认'}）</span>{' '}
                  <button type="button" className="text-accent hover:underline" onClick={() => onOpen(later.eventId)}>记录变化</button>
                </li>
              ))}
            </ul>
          </Notice></div>
        )}
        {item.canConfirm && <button type="button" className="btn btn-primary mt-2" disabled={busy} onClick={() => send('confirm')}>已核对，以上公告都没有改变这笔交易</button>}
        {item.reason === 'overdue' && <div className="mt-2"><Notice>预计结束日已过。请找到完成、终止或延期的公告，在那份公告上记录结果。</Notice></div>}
        <p className="mt-1 text-muted">
          {event.market.label} · {formatDateTime(event.publishedAt)} · <a className="text-accent hover:underline" href={event.sourceUrl} target="_blank" rel="noreferrer">打开官方原文</a>
        </p>
      </header>
      <div className="space-y-4 p-4">
        <div className="max-w-xs">
          <Field label="条款类型" hint={kind === 'DEAL' ? '只有公告公司是被收购方时才选并购' : undefined}>
            <Select id="review-kind" options={kinds} value={kind} onChange={(change) => setKind(change.target.value)} />
          </Field>
        </div>
        {kind === 'DEAL' && <ProgressForm item={item} data={data} value={progress} onChange={setProgress} />}
        {fields.filter((field) => field.kind === kind).map((field) => {
          const value = values[field.code];
          const options = item.candidates.filter((candidate) => candidate.field === field.code);
          return (
            <fieldset key={field.code} className="rounded-md border border-line p-3">
              <legend className="px-1 font-medium">{field.label}</legend>
              {options.map((candidate) => (
                <label key={String(candidate.value)} className="mb-2 flex cursor-pointer items-start gap-2">
                  <input
                    type="radio"
                    name={`${event.id}-${field.code}`}
                    className="mt-1 accent-accent"
                    checked={value?.quote === candidate.quote && value?.value === candidate.value}
                    onChange={() => setValues({ ...values, [field.code]: candidate })}
                  />
                  <span className="min-w-0 break-words">
                    <b className="font-semibold tabular-nums">{candidate.value}</b>
                    <span className="block text-xs text-muted">“{candidate.quote}” <a className="text-accent hover:underline" href={quoteLink(candidate)} target="_blank" rel="noreferrer">{candidate.document}，第 {candidate.offset} 字符</a></span>
                  </span>
                </label>
              ))}
              <div className="grid gap-2 sm:grid-cols-[10rem_minmax(0,1fr)_auto]">
                <input
                  aria-label={`${field.label}的值`}
                  className="field tabular-nums"
                  type={field.type === 'date' ? 'date' : 'text'}
                  inputMode={field.type === 'number' ? 'decimal' : undefined}
                  placeholder="不填则不发布"
                  value={value?.value ?? ''}
                  onChange={(change) => update(field.code, { value: change.target.value })}
                />
                <input aria-label={`${field.label}的原文摘录`} className="field" maxLength={1000} placeholder="原文摘录（必填）" value={value?.quote ?? ''} onChange={(change) => update(field.code, { quote: change.target.value, offset: null, document: '原文', url: null })} />
                <button type="button" className="btn btn-text" disabled={!value} onClick={() => setValues({ ...values, [field.code]: undefined })}>不发布</button>
              </div>
            </fieldset>
          );
        })}
        <div className="flex flex-wrap gap-2">
          <button type="button" className="btn btn-primary" disabled={busy || (chosen.length === 0 && !progressed)} onClick={() => send('approve', { kind, fields: chosen, progress: kind === 'DEAL' ? { ...progress, status: progress.status || null } : undefined })}>{chosen.length > 0 ? `核对无误，发布 ${chosen.length} 项` : '核对无误，发布状态'}</button>
          <button type="button" className="btn" disabled={busy} onClick={() => send('reject')}>{item.current.length > 0 || item.progress ? '撤下这份公告的记录' : item.deal ? '没有改变这笔交易' : '没有可发布的条款'}</button>
        </div>
      </div>
    </article>
  );
}

function TermQueue({ opened, onOpen }) {
  const query = useQuery(`/api/v1/review/terms${queryString({ eventId: opened })}`);
  const [selected, setSelected] = useState(null);
  const [state, setState] = useState({ busy: false, error: null });
  const queue = query.data?.items ?? [];
  const extra = query.data?.opened;
  const items = extra && extra.event.id === opened && !queue.some((item) => item.event.id === opened) ? [extra, ...queue] : queue;
  const waiting = opened && !selected && query.loading && !items.some((item) => item.event.id === opened);
  const current = items.find((item) => item.event.id === (selected ?? opened)) ?? items[0];

  const decide = async (body) => {
    setState({ busy: true, error: null });
    try {
      query.setData(await api.reviewTerms(body));
      setSelected(null);
      if (opened) onOpen(undefined);
      setState({ busy: false, error: null });
    } catch (error) {
      setState({ busy: false, error: error.message });
      // 409: the filing changed while this form was open, so the form has to start from the new version.
      if (error.status === 409) query.reload();
    }
  };

  return (
    <QueryState query={query}>
      {items.length === 0 ? <div className="card"><Empty title="没有待复核的条款">新的并购和回购公告会出现在这里。</Empty></div> : (
        <div className="grid items-start gap-4 lg:grid-cols-[320px_minmax(0,1fr)]">
          <section className="card max-h-60 overflow-y-auto lg:max-h-[75dvh]" aria-label="待复核列表">
            {items.map((item) => (
              <button key={item.event.id} type="button" aria-current={item === current || undefined} onClick={() => setSelected(item.event.id)} className={`block w-full border-b border-line px-4 py-2.5 text-left last:border-b-0 focus-visible:-outline-offset-2 ${item === current ? 'bg-accent-soft' : 'hover:bg-sunken'}`}>
                <span className="flex items-center justify-between gap-2"><span className="truncate font-medium">{displayTicker(item.event.ticker)} {item.event.companyName}</span><Tag>{REASONS[item.reason]}</Tag></span>
                <span className="block truncate text-muted">{item.event.eventLabel}</span>
              </button>
            ))}
          </section>
          <div className="min-w-0 space-y-3">
            {state.error && <Notice tone="danger">{state.error}</Notice>}
            {waiting ? <p className="card px-4 py-12 text-center text-muted" role="status">加载中…</p> : <TermForm key={current.reviewToken} item={current} data={query.data} busy={state.busy} onDecide={decide} onOpen={(id) => { setSelected(null); onOpen(id); }} />}
          </div>
        </div>
      )}
    </QueryState>
  );
}

function Audit() {
  const query = useQuery('/api/v1/review/audit');
  const [error, setError] = useState(null);
  const report = query.data;
  const next = useMemo(() => report?.items.find((item) => !item.verdict), [report]);
  const run = async (action) => {
    setError(null);
    try {
      query.setData(await action);
    } catch (failure) {
      setError(failure.message);
    }
  };
  return (
    <QueryState query={query}>
      {report && (
        <div className="space-y-4">
          <section className="card flex flex-wrap items-center justify-between gap-4 p-4">
            <div>
              <p className="text-2xl font-semibold tabular-nums">{report.judged > 0 ? formatProbability(report.accuracy) : '尚未开始'}</p>
              <p className="text-muted">
                {report.size > 0 ? `已核对 ${report.judged} / ${report.size} 条` : '随机抽取最近 30 天的 100 条事件，对照原文判断分类'}
                {report.judged > 0 && `，95% 区间 ${formatProbability(report.accuracyLow)} 至 ${formatProbability(report.accuracyHigh)}`}。目标不低于 90%。
              </p>
              {report.size > 0 && report.size < 100 && <p className="text-muted">最近 30 天只有 {report.size} 条事件，还不够 100 条。</p>}
            </div>
            <button type="button" className="btn" onClick={() => run(api.startAudit())}>{report.size > 0 ? '重新抽样' : '开始抽查'}</button>
          </section>
          {error && <Notice tone="danger">{error}</Notice>}
          {next && (
            <section className="card space-y-3 p-4">
              <p className="text-muted">{next.market} · {displayTicker(next.ticker)} {next.companyName}</p>
              <p className="break-words text-base">{next.title}</p>
              <p>系统分类：<b className="font-semibold">{next.category}</b> · {next.label}</p>
              <div className="flex flex-wrap gap-2">
                <a className="btn" href={next.sourceUrl} target="_blank" rel="noreferrer">打开官方原文</a>
                <button type="button" className="btn btn-primary" onClick={() => run(api.judgeAudit(next.eventId, 'correct'))}>分类正确</button>
                <button type="button" className="btn" onClick={() => run(api.judgeAudit(next.eventId, 'wrong'))}>分类错误</button>
              </div>
            </section>
          )}
          {report.items.some((item) => item.verdict === 'wrong') && (
            <section className="card">
              <h2 className="border-b border-line px-4 py-3 font-semibold">分类错误的事件</h2>
              <ul>{report.items.filter((item) => item.verdict === 'wrong').map((item) => <li key={item.eventId} className="break-words border-b border-line px-4 py-2 last:border-b-0">{item.title}<span className="block text-muted">{item.category} · {item.label}</span></li>)}</ul>
            </section>
          )}
        </div>
      )}
    </QueryState>
  );
}

const formatSeconds = (value) => (value === null ? '—' : value < 120 ? `${value} 秒` : `${(value / 60).toFixed(1)} 分钟`);

function Operations() {
  const query = useQuery('/api/v1/review/operations', { refreshMs: 60000 });
  const mail = query.data?.mail;
  return (
    <QueryState query={query}>
      {query.data && (
        <div className="grid items-start gap-4 lg:grid-cols-2">
          <section className="card overflow-hidden">
            <h2 className="border-b border-line px-4 py-3 font-semibold">连续采集（目标 14 天）</h2>
            <ul>
              {query.data.sources.map((source) => (
                <li key={source.source} className="border-b border-line px-4 py-3 last:border-b-0">
                  <span className="flex justify-between"><span className="font-medium uppercase">{source.source}</span><span className="tabular-nums">{(source.continuousHours / 24).toFixed(1)} 天，{source.passed ? '已达标' : '未达标'}</span></span>
                  <span className="text-xs text-muted">{source.runningSince ? `从 ${formatDateTime(source.runningSince)} 起没有中断` : '最近 75 分钟没有无告警的采集'}，14 天内中断 {source.gapsIn14Days} 次，告警或失败记录 {source.problemsIn14Days} 条</span>
                  <span className="block text-xs text-muted">14 天内新增 {source.addedIn14Days} 条，分布在 {source.daysWithEvents} 天（至少需要 {source.minDaysWithEvents} 天），{source.lastAddedAt ? `最近一次新增 ${formatDateTime(source.lastAddedAt)}` : '还没有新增'}</span>
                </li>
              ))}
            </ul>
          </section>
          <section className="card overflow-hidden">
            <h2 className="border-b border-line px-4 py-3 font-semibold">SEC 每日核对</h2>
            {query.data.comparedDays.length === 0 ? <Empty title="还没有核对记录">每个工作日结束后，会与 SEC 官方每日索引逐条比对。</Empty> : (
              <table className="w-full text-left tabular-nums">
                <thead className="bg-sunken text-xs text-muted"><tr>{['日期', '官方索引', '补采', '无法读取', '结果'].map((label) => <th key={label} scope="col" className="px-4 py-2 font-medium">{label}</th>)}</tr></thead>
                <tbody>
                  {query.data.comparedDays.map((day) => (
                    <tr key={day.day} className="border-t border-line">
                      <th scope="row" className="whitespace-nowrap px-4 py-2 font-medium">{day.day}</th>
                      <td className="px-4 py-2">{day.listed}</td>
                      <td className="px-4 py-2">{day.addedFromIndex}</td>
                      <td className="px-4 py-2">{day.unreadable}</td>
                      <td className="whitespace-nowrap px-4 py-2">{!day.complete ? '补采中' : day.unreadable > 0 ? '有缺失' : '已齐全'}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </section>
          <section className="card overflow-hidden">
            <h2 className="border-b border-line px-4 py-3 font-semibold">即时邮件延迟（30 天）</h2>
            <dl className="px-4 py-2">
              {[
                ['已发送', mail.sent],
                ['发送失败次数', mail.failedAttempts],
                ['公告发布到发出，中位数', formatSeconds(mail.publishedToSentP50)],
                ['公告发布到发出，95 分位', formatSeconds(mail.publishedToSentP95)],
                ['本站可见到发出，中位数', formatSeconds(mail.availableToSentP50)],
                ['本站可见到发出，95 分位', formatSeconds(mail.availableToSentP95)],
              ].map(([label, value]) => <div key={label} className="flex justify-between gap-4 border-b border-line py-2 last:border-b-0"><dt>{label}</dt><dd className="font-semibold tabular-nums">{value}</dd></div>)}
            </dl>
            <p className="px-4 pb-3 text-xs text-muted">“发出”指邮件服务器已接收，不代表用户已收到。</p>
          </section>
        </div>
      )}
    </QueryState>
  );
}

const TABS = [{ code: 'terms', label: '条款复核' }, { code: 'audit', label: '分类抽查' }, { code: 'operations', label: '运行情况' }];

export default function ReviewPage({ params, go }) {
  const { reviewer } = useSession();
  const tab = TABS.some((item) => item.code === params.tab) ? params.tab : 'terms';
  if (!reviewer) return <div className="card"><Empty title="只有复核人员可以使用">在后端配置 EVENT_ALPHA_REVIEWERS 中加入你的注册邮箱，然后重启后端。</Empty></div>;
  return (
    <>
      <PageTitle title="复核">对照原文核对条款和分类，核对后的条款才会向用户显示。</PageTitle>
      <div className="card mb-4"><Tabs label="复核" items={TABS} value={tab} onChange={(code) => go('review', { tab: code })} /></div>
      {tab === 'terms' && <TermQueue opened={params.event} onOpen={(event) => go('review', { event })} />}
      {tab === 'audit' && <Audit />}
      {tab === 'operations' && <Operations />}
    </>
  );
}
