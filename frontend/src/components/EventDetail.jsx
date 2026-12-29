import { useState } from 'react';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { formatDateTime, formatMarketTime } from '../lib/format';
import { api } from '../services/api';
import DealProgress from './DealProgress';
import { displayTicker } from './EventRow';
import TermsSection from './TermsSection';
import { MethodLink, Notice, QueryState, ScoreBadge, Tag } from './ui';

const SCORE_PARTS = [
  ['impact', '影响力', '45%'],
  ['certainty', '确定性', '25%'],
  ['urgency', '时效性', '20%'],
  ['directionClarity', '方向明确度', '10%'],
];
const REVISION_LABELS = { first_seen: '首次采集', source_changed: '公告内容有变化', reclassified: '分类规则更新' };

function Section({ title, children }) {
  return (
    <section className="border-t border-line px-4 py-4">
      <h3 className="mb-2 font-semibold">{title}</h3>
      {children}
    </section>
  );
}

function ScoreParts({ score }) {
  if (score.locked) {
    return (
      <p className="text-muted">
        分项得分（影响力、确定性、时效性、方向明确度）在 Pro 套餐提供。{' '}
        <a className="font-medium text-accent hover:underline" href={routeTo('plans', { from: 'score' })}>查看套餐</a>
      </p>
    );
  }
  return (
    <dl className="space-y-2">
      {SCORE_PARTS.map(([key, label, weight]) => (
        <div key={key} className="grid grid-cols-[9rem_minmax(0,1fr)_2rem] items-center gap-3">
          <dt>{label} <span className="text-xs text-muted">权重 {weight}</span></dt>
          <dd className="h-2 overflow-hidden rounded-full bg-sunken ring-1 ring-inset ring-line">
            <div className="h-full bg-accent" style={{ width: `${score[key]}%` }} />
          </dd>
          <dd className="text-right font-medium tabular-nums">{score[key]}</dd>
        </div>
      ))}
    </dl>
  );
}

function Versions({ event, paid }) {
  const query = useQuery(paid ? `/api/events/${event.id}/versions` : null);
  if (!paid) {
    return <p className="text-muted">当前为第 {event.version} 版。逐版对照在 Pro 套餐提供。</p>;
  }
  return (
    <QueryState query={query}>
      <ol className="space-y-2">
        {query.data?.items.map((version) => (
          <li key={version.version} className="grid grid-cols-[3.5rem_minmax(0,1fr)] gap-x-3">
            <span className="font-medium">第 {version.version} 版</span>
            <span className="min-w-0">
              <span className="block break-words">{version.eventType}</span>
              <span className="text-xs text-muted">
                {formatDateTime(version.recordedAt)} · {REVISION_LABELS[version.revisionReason] ?? version.revisionReason}
              </span>
            </span>
          </li>
        ))}
      </ol>
    </QueryState>
  );
}

function WatchButton({ event }) {
  const { user, openAuth } = useSession();
  const [state, setState] = useState({ status: 'idle' });

  if (event.ticker.startsWith('CIK')) return null;
  const save = async () => {
    if (!user) {
      openAuth('login');
      return;
    }
    setState({ status: 'saving' });
    try {
      await api.saveWatch({ market: event.market.code, ticker: event.ticker, companyName: event.companyName });
      setState({ status: 'saved' });
    } catch (error) {
      setState({ status: 'failed', message: error.message });
    }
  };
  return (
    <>
      <button type="button" className="btn" disabled={state.status === 'saving' || state.status === 'saved'} onClick={save}>
        {state.status === 'saved' ? '已加入自选' : '加入自选'}
      </button>
      {state.message && <div className="w-full"><Notice tone="danger">{state.message}</Notice></div>}
    </>
  );
}

export default function EventDetail({ id }) {
  const { paid, scope, reviewer } = useSession();
  const query = useQuery(`/api/events/${encodeURIComponent(id)}`, { scope });
  const event = query.data?.id === id ? query.data : null;

  return (
    <QueryState query={{ ...query, data: event }}>
      {event && (
        <article>
          <div className="px-4 pb-4 pt-4">
            <div className="flex items-start gap-3">
              <ScoreBadge score={event.score} large />
              <div className="min-w-0">
                <p className="text-muted">{event.market.label} · {displayTicker(event.ticker)}</p>
                <h2 className="text-lg font-semibold leading-snug">{event.companyName}</h2>
              </div>
            </div>
            <p className="mt-3 break-words text-base leading-relaxed">{event.eventType}</p>
            <div className="mt-2 flex flex-wrap gap-1.5">
              <Tag tone="accent">{event.eventLabel}</Tag>
              <Tag>{event.score.rating} 级 {event.score.actionLabel}</Tag>
              <Tag>方向：{event.direction.label}</Tag>
              {event.riskTags.map((tag) => <Tag key={tag} tone="warm">{tag}</Tag>)}
            </div>
            <div className="mt-4 flex flex-wrap gap-2">
              <a className="btn btn-primary" href={event.sourceUrl} target="_blank" rel="noreferrer">打开官方原文</a>
              <WatchButton key={event.id} event={event} />
              {(event.terms ? event.terms.kind === 'DEAL' : event.category.code === 'M_AND_A') && (
                <a className="btn" href={routeTo('tools', { event: event.id })}>计算价差</a>
              )}
              {reviewer && <a className="btn" href={routeTo('review', { event: event.id })}>复核</a>}
              {event.publicPath && <a className="btn" href={event.publicPath}>公开页面</a>}
            </div>
          </div>

          {event.terms && <Section title={`${event.terms.kindLabel}条款`}><TermsSection terms={event.terms} market={event.market.code} /></Section>}

          {event.dealProgress && <Section title="交易进展"><DealProgress deal={event.dealProgress} eventId={event.id} market={event.market.code} /></Section>}

          <Section title="优先级评分">
            <ScoreParts score={event.score} />
            <p className="mt-2 text-xs text-muted">
              {event.manualReview
                ? '规则无法确定类型，请以原文为准。'
                : '按公告标题、表单和事项编号由规则计算，只表示值得先看的程度，不预测涨跌。'}{' '}
              <MethodLink to="priority">评分公式</MethodLink>
            </p>
          </Section>

          {(event.summary || event.relatedParty) && (
            <Section title="公告要点">
              {event.summary && <p className="break-words leading-relaxed">{event.summary}</p>}
              {event.relatedParty && <p className="mt-1 break-words text-muted">申报人：{event.relatedParty}</p>}
            </Section>
          )}

          <Section title="时间与来源">
            <dl className="grid grid-cols-[auto_minmax(0,1fr)] gap-x-4 gap-y-1.5">
              <dt className="text-muted">官方发布</dt>
              <dd className="tabular-nums">
                {formatDateTime(event.publishedAt)}
                <span className="block text-xs text-muted">{formatMarketTime(event.publishedAt, event.market.code)}</span>
              </dd>
              <dt className="text-muted">{event.firstSeenBasis === 'live' ? '首次采集' : '快照保存'}</dt>
              <dd className="tabular-nums">
                {formatDateTime(event.firstSeenAt)}
                {event.firstSeenBasis !== 'live' && <span className="block text-xs text-muted">来自旧版快照，不是真实首次采集时间</span>}
              </dd>
              <dt className="text-muted">来源</dt>
              <dd>{event.sourceName}{event.formType && ` · ${event.formType}`}</dd>
            </dl>
          </Section>

          <Section title="修订记录">
            <Versions key={`${event.id}:${event.version}`} event={event} paid={paid} />
          </Section>
        </article>
      )}
    </QueryState>
  );
}
