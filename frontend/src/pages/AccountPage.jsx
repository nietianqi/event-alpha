import { useEffect, useRef, useState } from 'react';
import { Empty, Field, Notice, PageTitle, QueryState } from '../components/ui';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { formatCny, formatDate, formatDateTime } from '../lib/format';
import { api, trackFunnel } from '../services/api';

const STATUS = {
  pending: '待付款', paid: '已付款', refunded: '已退款', expired: '已过期', failed: '付款失败', review: '金额不符，待人工核对',
};
const PLAN_NAMES = { free: 'Free', pro: 'Pro', desk: 'Desk' };
const POLL_LIMIT = 20;

/** Access starts when the payment platform confirms, which can be a few seconds after the redirect. */
function CheckoutResult({ order, orders, cancelled }) {
  const { refresh } = useSession();
  const [polls, setPolls] = useState(0);
  const reported = useRef(false);
  const paid = order?.status === 'paid';
  const queued = paid && new Date(order.periodStart) > new Date();
  const waiting = !cancelled && (!order || order.status === 'pending');

  useEffect(() => {
    if (!waiting || polls >= POLL_LIMIT) return undefined;
    const timer = setTimeout(() => {
      orders.reload();
      setPolls(polls + 1);
    }, 3000);
    return () => clearTimeout(timer);
  }, [waiting, polls, orders.reload]);
  useEffect(() => {
    if (paid && !reported.current) {
      reported.current = true;
      trackFunnel('payment_success', 'checkout');
      refresh();
    }
  }, [paid, refresh]);

  if (queued) return <Notice>付款成功。{PLAN_NAMES[order.plan]} 会在当前套餐结束后开始，从 {formatDate(order.periodStart)} 到 {formatDate(order.periodEnd)}。</Notice>;
  if (paid) return <Notice>付款成功，{PLAN_NAMES[order.plan]} 已开通，有效期到 {formatDate(order.periodEnd)}。</Notice>;
  if (cancelled) return <Notice>你取消了付款，没有扣费。</Notice>;
  if (!waiting) return <Notice tone="danger">这笔订单的状态是：{STATUS[order.status]}。</Notice>;
  return polls < POLL_LIMIT
    ? <Notice>正在等待支付平台确认，通常只需几秒…</Notice>
    : <Notice>支付平台还没有确认。如果已经扣款，确认后会自动开通，不需要再次付款。</Notice>;
}

export default function AccountPage({ params, go }) {
  const { user, scope, setUser, signOut, openAuth } = useSession();
  const orders = useQuery(user ? '/api/v1/billing/orders' : null, { scope: user?.id });
  const [nickname, setNickname] = useState(user?.nickname ?? '');
  const [message, setMessage] = useState(null);

  useEffect(() => setNickname(user?.nickname ?? ''), [user?.nickname, scope]);

  if (!user) {
    return (
      <div className="card">
        <Empty title="还没有登录"><button type="button" className="btn btn-primary mt-3" onClick={() => openAuth('login')}>登录</button></Empty>
      </div>
    );
  }

  const save = async (event) => {
    event.preventDefault();
    try {
      const { user: updated } = await api.updateNickname(nickname);
      setUser(updated);
      setMessage({ text: '已保存' });
    } catch (error) {
      setMessage({ text: error.message, tone: 'danger' });
    }
  };
  const leave = async () => {
    await signOut();
    go('today');
  };

  return (
    <>
      <PageTitle title="账户" actions={<button type="button" className="btn" onClick={leave}>退出登录</button>}>{user.email}</PageTitle>
      {params.checkout && (
        <div className="mb-4">
          <CheckoutResult
            orders={orders}
            order={orders.data?.items.find((order) => order.orderId === params.order)}
            cancelled={params.checkout === 'cancelled'}
          />
        </div>
      )}
      <div className="grid items-start gap-4 lg:grid-cols-[340px_minmax(0,1fr)]">
        <div className="space-y-4">
          <section className="card p-4">
            <h2 className="font-semibold">当前套餐</h2>
            <p className="mt-2 text-2xl font-semibold">{PLAN_NAMES[user.plan]}</p>
            <p className="text-muted">{user.planExpiresAt ? `有效期到 ${formatDate(user.planExpiresAt)}，${user.nextPlan ? `之后接着使用 ${PLAN_NAMES[user.nextPlan]}，到 ${formatDate(user.nextPlanExpiresAt)}` : '到期自动回到 Free'}` : `公告延迟 ${user.capabilities.delayMinutes} 分钟`}</p>
            <a className="btn mt-3 w-full" href={routeTo('plans', { from: 'account' })}>{user.plan === 'free' ? '查看套餐' : '续费或更换'}</a>
          </section>
          <form className="card space-y-3 p-4" onSubmit={save}>
            <Field label="昵称"><input id="account-nickname" className="field" minLength={2} maxLength={24} required value={nickname} onChange={(event) => setNickname(event.target.value)} /></Field>
            {message && <Notice tone={message.tone}>{message.text}</Notice>}
            <button type="submit" className="btn w-full" disabled={nickname.trim() === user.nickname}>保存</button>
          </form>
        </div>
        <section className="card overflow-hidden">
          <h2 className="border-b border-line px-4 py-3 font-semibold">订单</h2>
          <QueryState query={orders}>
            {orders.data?.items.length === 0 && <Empty title="还没有订单" />}
            <ul>
              {orders.data?.items.map((order) => (
                <li key={order.orderId} className="flex flex-wrap items-center justify-between gap-x-4 gap-y-1 border-b border-line px-4 py-3 last:border-b-0">
                  <span className="min-w-0">
                    <span className="font-medium">{PLAN_NAMES[order.plan]} {order.cycle === 'yearly' ? '一年' : '一个月'}</span>
                    <span className="block text-xs text-muted">
                      {formatDateTime(order.createdAt)}
                      {order.periodStart && ` · 有效期 ${formatDate(order.periodStart)} 至 ${formatDate(order.periodEnd)}`}
                    </span>
                  </span>
                  <span className="flex items-center gap-3">
                    <span className="tabular-nums">{formatCny(order.amountCny)}</span>
                    <span className="text-muted">{STATUS[order.status]}{order.refundedCny > 0 && order.status === 'paid' && `，已退 ${formatCny(order.refundedCny)}`}</span>
                    {order.checkoutUrl && <a className="btn" href={order.checkoutUrl}>继续付款</a>}
                  </span>
                </li>
              ))}
            </ul>
          </QueryState>
        </section>
      </div>
    </>
  );
}
