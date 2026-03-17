export default function StrategyAndPricing({ templates, plans }) {
  return (
    <div className="section-block">
      <div className="section-title-row align-start">
        <div>
          <p className="eyebrow">收费验证</p>
          <h2>策略模板与会员分层</h2>
        </div>
        <p className="section-copy">
          MVP 先卖实时提醒、评分和筛选；团队版再补 API、Webhook 和协作能力。
        </p>
      </div>

      <div className="subgrid-two">
        <section className="surface-card">
          <div className="section-title-row compact-row">
            <h3>策略模板</h3>
          </div>
          <div className="template-list">
            {templates.map((template) => (
              <article className="template-card" key={template.id}>
                <div className="row-between wrap">
                  <h4>{template.title}</h4>
                  <span className="tiny-pill">样本 {template.sampleSize}</span>
                </div>
                <p>{template.description}</p>
                <div className="tag-row">
                  {template.markets.map((market) => <span className="soft-chip" key={market.code}>{market.label}</span>)}
                </div>
                <div className="template-meta">
                  <div><span>入场条件</span><strong>{template.entryCondition}</strong></div>
                  <div><span>无效条件</span><strong>{template.invalidation}</strong></div>
                  <div><span>风险点</span><strong>{template.riskPoint}</strong></div>
                </div>
                <div className="stats-grid compact-grid">
                  <div><span>平均收益</span><strong>{template.averageReturn}%</strong></div>
                  <div><span>最大回撤</span><strong>{template.maxDrawdown}%</strong></div>
                </div>
              </article>
            ))}
          </div>
        </section>

        <section className="surface-card">
          <div className="section-title-row compact-row">
            <h3>订阅方案</h3>
          </div>
          <div className="pricing-list">
            {plans.map((plan) => (
              <article className="pricing-card" key={plan.tier}>
                <span className="tiny-pill">{plan.tier}</span>
                <h4>{plan.title}</h4>
                <p>{plan.description}</p>
              </article>
            ))}
          </div>
        </section>
      </div>
    </div>
  );
}