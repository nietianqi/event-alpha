function formatTime(value) {
  return new Date(value).toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
}

export default function EventFeed({ items, selectedEventId, onSelect, loading }) {
  if (loading) {
    return <div className="surface-card empty-state">事件流加载中…</div>;
  }

  if (!items.length) {
    return <div className="surface-card empty-state">当前筛选条件下暂无事件。</div>;
  }

  return (
    <div className="event-feed">
      {items.map((item) => (
        <button
          key={item.id}
          className={`feed-card ${selectedEventId === item.id ? 'is-active' : ''}`}
          onClick={() => onSelect(item.id)}
        >
          <div className="row-between">
            <div className="meta-strip wrap">
              <span className="tiny-pill">{item.market.label}</span>
              <span className="tiny-pill subtle">{item.category.label}</span>
              <span className={`direction-pill direction-${item.direction.code.toLowerCase()}`}>{item.direction.label}</span>
            </div>
            <span className={`rating-pill rating-${item.score.rating.toLowerCase()}`}>{item.score.rating}</span>
          </div>
          <h3>{item.companyName}</h3>
          <p className="feed-title">{item.eventType}</p>
          <p className="feed-summary">{item.summary}</p>
          <div className="row-between meta-strip wrap">
            <span>{item.ticker}</span>
            <span>{formatTime(item.publishedAt)}</span>
            <span>总分 {item.score.total}</span>
          </div>
        </button>
      ))}
    </div>
  );
}