const SCORE_LABELS = [
  ['tradability', '可交易性'],
  ['timeliness', '时效性'],
  ['certainty', '确定性'],
  ['directionClarity', '方向清晰度'],
  ['recurrence', '历史复现度'],
  ['crowding', '拥挤度折扣'],
  ['riskPremium', '风险收益比'],
];

function formatPercent(value) {
  const prefix = value > 0 ? '+' : '';
  return `${prefix}${value}%`;
}

export default function EventDetailCard({ event, loading }) {
  if (loading) {
    return <div className="surface-card empty-state">事件详情加载中…</div>;
  }

  if (!event) {
    return <div className="surface-card empty-state">请选择左侧事件查看详情。</div>;
  }

  return (
    <article className="surface-card detail-card">
      <div className="row-between wrap gap-12">
        <div>
          <div className="meta-strip wrap">
            <span className="tiny-pill">{event.market.label}</span>
            <span className="tiny-pill subtle">{event.category.label}</span>
            <span className={`direction-pill direction-${event.direction.code.toLowerCase()}`}>{event.direction.label}</span>
          </div>
          <h3>{event.companyName}</h3>
          <p className="detail-subtitle">{event.ticker} · {event.eventType}</p>
        </div>
        <div className="score-summary">
          <span className={`rating-pill rating-${event.score.rating.toLowerCase()}`}>{event.score.rating}</span>
          <strong>{event.score.total}</strong>
          <small>{event.score.actionLabel}</small>
        </div>
      </div>

      <p className="detail-summary">{event.summary}</p>

      <div className="detail-meta-grid">
        <div>
          <span className="meta-label">来源</span>
          <a href={event.sourceUrl} target="_blank" rel="noreferrer">{event.sourceName}</a>
        </div>
        <div>
          <span className="meta-label">时间敏感度</span>
          <strong>{event.timeSensitivity}</strong>
        </div>
        <div>
          <span className="meta-label">交易窗口</span>
          <strong>{event.tradingWindow}</strong>
        </div>
        <div>
          <span className="meta-label">置信度</span>
          <strong>{Math.round(event.confidence * 100)}%</strong>
        </div>
      </div>

      <div className="score-grid">
        {SCORE_LABELS.map(([key, label]) => (
          <div className="score-row" key={key}>
            <div className="row-between">
              <span>{label}</span>
              <strong>{event.score[key]}</strong>
            </div>
            <div className="score-bar-track">
              <div className="score-bar-fill" style={{ width: `${event.score[key]}%` }} />
            </div>
          </div>
        ))}
      </div>

      <div className="detail-panels">
        <section>
          <h4>适合玩法</h4>
          <div className="tag-row">
            {event.suitableActions.map((item) => <span className="soft-chip" key={item}>{item}</span>)}
          </div>
        </section>
        <section>
          <h4>风险标签</h4>
          <div className="tag-row">
            {event.riskTags.map((item) => <span className="danger-chip" key={item}>{item}</span>)}
          </div>
        </section>
      </div>

      <div className="detail-panels two-columns">
        <section>
          <h4>历史样本</h4>
          <div className="stats-grid compact-grid">
            <div><span>胜率</span><strong>{event.historical.winRate}%</strong></div>
            <div><span>样本数</span><strong>{event.historical.sampleSize}</strong></div>
            <div><span>T+3 平均</span><strong>{formatPercent(event.historical.averageReturnT3)}</strong></div>
            <div><span>最大回撤</span><strong>{formatPercent(event.historical.maxDrawdown)}</strong></div>
          </div>
        </section>
        <section>
          <h4>标准化翻译</h4>
          <div className="translation-list">
            <div><span>中文</span><strong>{event.translations.zh}</strong></div>
            <div><span>English</span><strong>{event.translations.en}</strong></div>
            <div><span>日本語</span><strong>{event.translations.ja}</strong></div>
          </div>
        </section>
      </div>

      <div className="detail-panels two-columns">
        <section>
          <h4>时间线</h4>
          <div className="timeline-list">
            {event.timeline.map((item) => (
              <div className="timeline-item" key={`${item.time}-${item.label}`}>
                <strong>{item.time}</strong>
                <span>{item.label}</span>
              </div>
            ))}
          </div>
        </section>
        <section>
          <h4>相似案例</h4>
          <div className="similar-case-list">
            {event.similarCases.map((item) => (
              <div className="similar-case" key={item.title}>
                <strong>{item.title}</strong>
                <span>{item.impact}</span>
              </div>
            ))}
          </div>
        </section>
      </div>
    </article>
  );
}