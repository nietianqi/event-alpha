import { useState } from 'react';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { api } from '../services/api';
import { Notice, QueryState } from './ui';

export default function EmailSettings() {
  const { scope, user } = useSession();
  const query = useQuery('/api/v1/email/settings', { scope });
  const [state, setState] = useState({ busy: false, error: null });
  const settings = query.data;

  const change = async (changes) => {
    setState({ busy: true, error: null });
    try {
      query.setData(await api.saveEmailSettings({ instant: settings.instant, digest: settings.digest, ...changes }));
      setState({ busy: false, error: null });
    } catch (error) {
      setState({ busy: false, error: error.message });
    }
  };
  const option = (name, title, description, allowed) => (
    <label className="flex cursor-pointer items-start gap-3 border-b border-line px-4 py-3 last:border-b-0">
      <input
        id={`email-${name}`}
        type="checkbox"
        className="mt-1 h-4 w-4 accent-accent"
        checked={settings[name]}
        disabled={state.busy || (!settings[name] && (!allowed || !settings.available))}
        onChange={(event) => change({ [name]: event.target.checked })}
      />
      <span><span className="block font-medium">{title}</span><span className="text-muted">{description}</span></span>
    </label>
  );

  return (
    <QueryState query={query}>
      {settings && (
        <>
          <div className="space-y-2 p-3 empty:hidden">
            {!settings.available && <Notice>发信邮箱还没有配置，暂时不能开启邮件。</Notice>}
            {state.error && <Notice tone="danger">{state.error}</Notice>}
            {settings.lastError && <Notice tone="danger">{settings.lastError}</Notice>}
          </div>
          {option('instant', '即时邮件', '规则或自选命中后马上发送，同时命中的合并为一封。自选股票的交易提价、延期或终止，经人工核对后也会发送，写明变更前后的值。', settings.instantAllowed)}
          {option('digest', '每日汇总', `每天 ${settings.digestTime} 发送过去 24 小时的提醒，没有提醒就不发。`, true)}
          <p className="px-4 py-3 text-muted">
            发送到 {user.email}，每封邮件都有退订链接。
            {!settings.instantAllowed && <a className="ml-1 font-medium text-accent hover:underline" href={routeTo('plans', { from: 'email' })}>即时邮件需要 Pro</a>}
          </p>
        </>
      )}
    </QueryState>
  );
}
