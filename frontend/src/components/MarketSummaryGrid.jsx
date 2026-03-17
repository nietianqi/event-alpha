function TopSignalCard({ signal, onSelectEvent }) {
  return (
    <button className="top-signal-card" onClick={() => onSelectEvent(signal.id)}>
      <div className="row-between">
        <span className="tiny-pill">{signal.market.label}</span>
        <span className={`rating-pill rating-${signal.score.rating.toLowerCase()}`}>{signal.score.rating}</span>
      </div>
      <h4>{signal.companyName}</h4>
      <p>{signal.eventType}</p>
      <div className="meta-strip">
        <span>{signal.ticker}</span>
        <span>总分 {signal.score.total}</span>
      </div>
    </button>
  );
}

export default function MarketSummaryGrid({ marketCards, categoryBreakdown, topSignals, loading, onSelectEvent }) {
  return (
    <div className="summary-layout">
      <div className="market-grid">
        {loading ? (
          <div className="empty-state">正在加载市场数据…</div>
        ) : (
          marketCards.map((market) => (
            <article className="market-card" key={market.market}>
              <div className="row-between">
                <span className="tiny-pill">{market.label}</span>
                <span className="score-pill">均分 {market.averageScore}</span>
              </div>
              <h3>{market.focus}</h3>
              <div className="market-stats">
                <div><strong>{market.todayEvents}</strong><span>今日新增</span></div>
                <div><strong>{market.highPriority}</strong><span>高优先级</span></div>
                <div><strong>{market.tradableWindow}</strong><span>可交易窗口</span></div>
              </div>
            </article>
          ))
        )}
      </div>

      <div className="subgrid-two">
        <section className="surface-card">
          <div className="section-title-row compact-row">
            <h3>事件分类热度</h3>
          </div>
          <div className="category-list">
            {categoryBreakdown.map((item) => (
              <div className="category-row" key={item.code}>
                <span>{item.label}</span>
                <strong>{item.count}</strong>
              </div>
            ))}
          </div>
        </section>

        <section className="surface-card">
          <div className="section-title-row compact-row">
            <h3>高分样本</h3>
          </div>
          <div className="top-signal-list">
            {topSignals.map((signal) => (
              <TopSignalCard key={signal.id} signal={signal} onSelectEvent={onSelectEvent} />
            ))}
          </div>
        </section>
      </div>
    </div>
  );
}