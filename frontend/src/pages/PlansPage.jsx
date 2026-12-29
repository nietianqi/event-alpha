import { useEffect, useState } from 'react';
import { Notice, PageTitle, QueryState } from '../components/ui';
import { useQuery } from '../hooks/useQuery';
import { routeTo } from '../hooks/useRoute';
import { useSession } from '../hooks/useSession';
import { formatCny, formatDate } from '../lib/format';
import { api, trackFunnel } from '../services/api';

const yesNo = (value) => (value ? '有' : '—');
const ROWS = [
  ['公告速度', (plan) => (plan.realtimeFeed ? '实时' : `延迟 ${plan.delayMinutes} 分钟`)],
  ['可查历史', (plan) => `最长 ${plan.historyMonths} 个月`],
  ['规则和自选合计', (plan) => `${plan.maxAlertRules} 条`],
  ['自选股票的交易提价、延期、终止提醒', (plan) => (plan.instantEmail ? '即时，列出变更前后的值' : '没有')],
  ['邮件提醒', (plan) => (plan.instantEmail ? '即时邮件加每日汇总' : '每日汇总')],
  ['已复核条款和原文摘录', (plan) => (plan.termsDelayHours ? `复核满 ${plan.termsDelayHours} 小时后可见` : '立即可见')],
  ['交易状态、对价、年化、预计结束日', () => '有'],
  ['盈亏平衡概率和公告前股价', (plan) => yesNo(plan.breakEven)],
  ['历史表现', (plan) => (plan.scoreBreakdown ? '完整分布和案例' : '只看样本数')],
  ['优先级分项得分', (plan) => yesNo(plan.scoreBreakdown)],
  ['公告修订历史', (plan) => yesNo(plan.versionHistory)],
  ['套利计算器', (plan) => (plan.breakEven ? '全部指标' : '价差、毛收益率和年化')],
  ['导出 CSV', (plan) => yesNo(plan.csvExport)],
  ['数据 API', (plan) => yesNo(plan.apiAccess)],
];

export default function PlansPage({ params }) {
  const { user, openAuth } = useSession();
  const plans = useQuery('/api/v1/billing/plans');
  const [yearly, setYearly] = useState(false);
  const [state, setState] = useState({ busy: false, error: null });
  const source = params.from ?? 'direct';

  useEffect(() => {
    trackFunnel('upgrade_modal_open', source);
  }, [source]);

  const buy = async (tier) => {
    if (!user) {
      openAuth('register');
      return;
    }
    setState({ busy: true, error: null });
    trackFunnel('checkout_start', source);
    try {
      const order = await api.startCheckout(tier, yearly ? 'yearly' : 'monthly');
      trackFunnel('checkout_opened', source);
      window.location.assign(order.checkoutUrl);
    } catch (error) {
      setState({ busy: false, error: error.message });
    }
  };

  const items = plans.data?.items ?? [];
  const rank = (tier) => items.findIndex((plan) => plan.tier === tier);
  const current = user?.plan ?? 'free';
  const button = (plan) => {
    if (plan.tier === 'free') return <span className="inline-flex min-h-[36px] items-center text-muted">{current === 'free' ? '当前套餐' : ''}</span>;
    const label = plan.tier === current ? '续费' : '购买';
    return (
      <button type="button" className={`btn w-full ${plan.tier === 'pro' ? 'btn-primary' : ''}`} disabled={state.busy || !plans.data.billingEnabled} onClick={() => buy(plan.tier)}>
        {plans.data.billingEnabled ? label : '暂未开放'}
      </button>
    );
  };
  /** Said before the payment, because the plan does not change at once in this case. */
  const timing = (plan) => {
    if (!user?.planExpiresAt || plan.tier === 'free' || plan.tier === current) return null;
    return rank(plan.tier) < rank(current)
      ? `${formatDate(user.planExpiresAt)} 当前套餐到期后才开始`
      : '立即生效，当前套餐的剩余时间顺延到它之后';
  };

  return (
    <>
      <PageTitle
        title="套餐"
        actions={(
          <div role="group" aria-label="付款周期" className="flex gap-2">
            {[false, true].map((value) => (
              <button key={String(value)} type="button" aria-pressed={yearly === value} className="btn aria-pressed:border-accent aria-pressed:bg-accent-soft aria-pressed:text-accent" onClick={() => setYearly(value)}>
                {value ? '按年' : '按月'}
              </button>
            ))}
          </div>
        )}
      >
        一次性付款，到期自动回到 Free，不会自动续费。
      </PageTitle>
      <div className="space-y-3">
        {plans.data && !plans.data.billingEnabled && <Notice>在线支付还没有开通，现在不能购买。</Notice>}
        {state.error && <Notice tone="danger">{state.error}</Notice>}
        <QueryState query={plans}>
          <div className="card hidden overflow-hidden md:block">
            <table className="w-full table-fixed text-left">
              <thead>
                <tr className="align-top">
                  <th scope="col" className="w-1/4 p-4"><span className="sr-only">功能</span></th>
                  {items.map((plan) => (
                    <th key={plan.tier} scope="col" className="border-l border-line p-4">
                      <span className="block text-base">{plan.title}</span>
                      <span className="mb-3 mt-1 block">
                        <span className="text-3xl font-semibold tabular-nums">{formatCny(yearly ? plan.yearlyCny : plan.monthlyCny)}</span>
                        {plan.monthlyCny > 0 && <span className="font-normal text-muted"> / {yearly ? '年' : '月'}</span>}
                      </span>
                      {button(plan)}
                      {timing(plan) && <span className="mt-1 block text-xs font-normal text-muted">{timing(plan)}</span>}
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {ROWS.map(([label, read]) => (
                  <tr key={label} className="border-t border-line">
                    <th scope="row" className="px-4 py-2.5 font-medium">{label}</th>
                    {items.map((plan) => <td key={plan.tier} className="border-l border-line px-4 py-2.5">{read(plan.capabilities)}</td>)}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          <div className="space-y-3 md:hidden">
            {items.map((plan) => (
              <section key={plan.tier} className="card p-4">
                <div className="flex items-baseline justify-between">
                  <h2 className="text-base font-semibold">{plan.title}</h2>
                  <p><span className="text-2xl font-semibold tabular-nums">{formatCny(yearly ? plan.yearlyCny : plan.monthlyCny)}</span>{plan.monthlyCny > 0 && <span className="text-muted"> / {yearly ? '年' : '月'}</span>}</p>
                </div>
                <dl className="my-3">
                  {ROWS.map(([label, read]) => (
                    <div key={label} className="flex justify-between gap-4 border-t border-line py-1.5"><dt className="text-muted">{label}</dt><dd>{read(plan.capabilities)}</dd></div>
                  ))}
                </dl>
                {button(plan)}
                {timing(plan) && <p className="mt-1 text-xs text-muted">{timing(plan)}</p>}
              </section>
            ))}
          </div>
          {plans.data?.historyStart && <p className="text-muted">事件库目前从 {formatDate(plans.data.historyStart)} 开始，早期数据不连续，历史会随运行逐步积累。</p>}
          <p className="text-muted">付款由 Stripe 处理，本站不保存银行卡信息。{user && <a className="text-accent hover:underline" href={routeTo('account')}>查看我的订单</a>}</p>
        </QueryState>
      </div>
    </>
  );
}
