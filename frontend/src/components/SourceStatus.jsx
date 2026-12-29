import { useState } from 'react';
import { formatAgo } from '../lib/format';
import { api } from '../services/api';
import { useSession } from '../hooks/useSession';
import { Notice, QueryState } from './ui';

const STATES = {
  ok: ['正常', 'bg-ok'],
  warning: ['有警告', 'bg-warm ring-1 ring-on-warm'],
  error: ['采集失败', 'bg-danger'],
  waiting: ['等待首次采集', 'bg-muted'],
};

export default function SourceStatus({ query }) {
  const { user } = useSession();
  const [message, setMessage] = useState(null);
  const states = Object.fromEntries((query.data?.sources ?? []).map((source) => [source.source, source]));

  const refresh = async () => {
    try {
      await api.refreshSources();
      setMessage({ text: '已开始采集，结果稍后更新。' });
      setTimeout(query.reload, 5000);
    } catch (error) {
      setMessage({ text: error.message, tone: 'danger' });
    }
  };

  return (
    <section className="card">
      <header className="flex items-center justify-between border-b border-line py-1.5 pl-4 pr-2">
        <h2 className="py-1.5 font-semibold">数据源</h2>
        {user && <button type="button" className="btn btn-text" onClick={refresh}>立即采集</button>}
      </header>
      <QueryState query={query}>
        <ul>
          {query.data?.sourceCatalog.map((source) => {
            const state = states[source.collector];
            const [label, dot] = source.enabled ? STATES[state?.status ?? 'waiting'] : ['已停用', 'bg-line'];
            const problem = state?.detail || state?.warnings?.[0];
            return (
              <li key={source.collector} className="border-b border-line px-4 py-2.5 last:border-b-0">
                <div className="flex items-center justify-between gap-3">
                  <a className="font-medium hover:underline" href={source.url} target="_blank" rel="noreferrer">{source.name}</a>
                  <span className="flex items-center gap-1.5 whitespace-nowrap">
                    <span className={`h-2 w-2 rounded-full ${dot}`} aria-hidden="true" />{label}
                  </span>
                </div>
                {source.enabled && (
                  <p className="text-xs text-muted">上次成功：{formatAgo(state?.lastSuccessAt)}</p>
                )}
                {problem && <p className={`mt-0.5 break-words text-xs ${state.status === 'ok' ? 'text-muted' : 'text-danger'}`}>{problem}</p>}
                {source.licenceStatus !== 'allowed' && <p className="mt-0.5 text-xs text-muted">{source.licence}</p>}
              </li>
            );
          })}
        </ul>
        {message && <div className="p-3"><Notice tone={message.tone}>{message.text}</Notice></div>}
      </QueryState>
    </section>
  );
}
