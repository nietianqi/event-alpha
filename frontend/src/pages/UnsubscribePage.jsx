import { useState } from 'react';
import { Notice } from '../components/ui';
import { api } from '../services/api';

/** Asks for a click, because mail scanners open links by themselves. */
export default function UnsubscribePage({ params }) {
  const [state, setState] = useState({ status: 'idle' });
  const stop = async () => {
    setState({ status: 'busy' });
    try {
      await api.unsubscribe(params.token);
      setState({ status: 'done' });
    } catch (error) {
      setState({ status: 'idle', error: error.message });
    }
  };
  return (
    <section className="card mx-auto max-w-md space-y-4 p-6 text-center">
      <h1 className="text-lg font-semibold">{state.status === 'done' ? '已停止发送邮件' : '停止接收 Event Alpha 邮件？'}</h1>
      <p className="text-muted">即时邮件和每日汇总都会关闭。网站内的提醒不受影响，之后可以在“提醒”页重新开启。</p>
      {state.error && <Notice tone="danger">{state.error}</Notice>}
      {state.status !== 'done' && <button type="button" className="btn btn-primary w-full" disabled={state.status === 'busy'} onClick={stop}>停止发送</button>}
    </section>
  );
}
