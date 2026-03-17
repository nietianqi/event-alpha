function formatTime(value) {
  return new Date(value).toLocaleString('zh-CN', {
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
  });
}

function formatWindow(total, offset, returned) {
  if (total === 0) {
    return '0 / 0';
  }
  const start = offset + 1;
  const end = offset + returned;
  return `${start}-${end} / ${total}`;
}

export default function EventFeed({
  items,
  selectedEventId,
  onSelect,
  loading,
  total,
  paging,
  onPreviousPage,
  onNextPage,
}) {
  if (loading) {
    return <div className="surface-card empty-state">Loading event stream...</div>;
  }

  if (!items.length) {
    return <div className="surface-card empty-state">No events match the selected filters.</div>;
  }

  return (
    <div className="event-feed-wrapper">
      <div className="feed-toolbar">
        <span className="filter-total">Showing {formatWindow(total, paging.offset, paging.returned)}</span>
        <div className="pagination-controls">
          <button
            type="button"
            className="soft-action"
            onClick={onPreviousPage}
            disabled={paging.offset <= 0}
          >
            Prev
          </button>
          <button
            type="button"
            className="soft-action"
            onClick={onNextPage}
            disabled={!paging.hasNext}
          >
            Next
          </button>
        </div>
      </div>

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
              <span>Score {item.score.total}</span>
            </div>
          </button>
        ))}
      </div>
    </div>
  );
}
