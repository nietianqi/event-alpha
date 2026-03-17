function MetricCard({ metric }) {
  return (
    <div className="metric-card">
      <span className="metric-label">{metric.label}</span>
      <strong className="metric-value">{metric.value}</strong>
      <span className="metric-note">{metric.note}</span>
    </div>
  );
}

export default function DashboardHeader({ platform, metrics, loading }) {
  return (
    <header className="hero-panel">
      <div className="hero-copy">
        <span className="eyebrow">Event Alpha</span>
        <h1>{platform?.tagline ?? '跨中美日港的事件驱动研究与预警平台'}</h1>
        <p>
          {platform?.positioning ?? '把公告和官方披露变成标准化、可筛选、可提醒、可复盘的事件对象。'}
        </p>
        <div className="hero-badges">
          <span className="badge">Java Backend</span>
          <span className="badge">React Frontend</span>
          <span className="badge">Mobile / Tablet / Desktop</span>
        </div>
      </div>
      <div className="hero-side">
        <div className="compliance-card">
          <span className="eyebrow">合规边界</span>
          <p>{platform?.complianceNote ?? '仅提供研究工具、提醒与历史统计，不构成投资建议。'}</p>
        </div>
        <div className="metrics-grid">
          {loading ? <div className="empty-state compact">正在加载平台数据…</div> : metrics.map((metric) => <MetricCard key={metric.label} metric={metric} />)}
        </div>
      </div>
    </header>
  );
}