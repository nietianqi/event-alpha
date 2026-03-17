function CalendarList({ calendar }) {
  return (
    <section className="surface-card">
      <div className="section-title-row compact-row">
        <h3>{calendar.title}</h3>
        <span className="tiny-pill">{calendar.today}</span>
      </div>
      <div className="list-stack">
        {calendar.items.map((item) => (
          <div className="list-item" key={item.id}>
            <div>
              <strong>{item.title}</strong>
              <p>{item.market.label} · {item.ticker} · {item.kind}</p>
            </div>
            <div className="list-item-side">
              <span>{item.date}</span>
              <span className="tiny-pill subtle">{item.status}</span>
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}

function WatchlistPanel({ watchlist }) {
  return (
    <section className="surface-card">
      <div className="section-title-row compact-row">
        <h3>{watchlist.title}</h3>
        <span className="tiny-pill">研究工作台</span>
      </div>
      <div className="list-stack">
        {watchlist.items.map((item) => (
          <div className="list-item" key={item.id}>
            <div>
              <strong>{item.companyName} · {item.ticker}</strong>
              <p>{item.market.label} · {item.thesis}</p>
              <div className="tag-row">
                {item.triggers.map((trigger) => <span className="soft-chip" key={trigger}>{trigger}</span>)}
              </div>
            </div>
            <div className="list-item-side">
              <span>暴露 {item.exposureScore}</span>
            </div>
          </div>
        ))}
      </div>
    </section>
  );
}

function BriefPanel({ brief }) {
  return (
    <section className="surface-card">
      <div className="section-title-row compact-row">
        <h3>{brief.title}</h3>
        <span className="tiny-pill">{brief.date}</span>
      </div>
      <div className="brief-sections">
        {brief.sections.map((section) => (
          <div key={section.title}>
            <h4>{section.title}</h4>
            <ul>
              {section.bullets.map((bullet) => <li key={bullet}>{bullet}</li>)}
            </ul>
          </div>
        ))}
      </div>
    </section>
  );
}

function AlertsPanel({ alerts }) {
  return (
    <section className="surface-card">
      <div className="section-title-row compact-row">
        <h3>提醒中心</h3>
        <span className="tiny-pill">实时订阅点</span>
      </div>
      <div className="alert-channel-list">
        {alerts.channels.map((channel) => (
          <div className="channel-card" key={channel.name}>
            <strong>{channel.name}</strong>
            <p>{channel.description}</p>
          </div>
        ))}
      </div>
      <ul className="plain-list">
        {alerts.rules.map((rule) => <li key={rule}>{rule}</li>)}
      </ul>
    </section>
  );
}

export default function WorkbenchPanels({ calendar, watchlist, brief, alerts }) {
  return (
    <div className="workbench-grid">
      <CalendarList calendar={calendar} />
      <WatchlistPanel watchlist={watchlist} />
      <BriefPanel brief={brief} />
      <AlertsPanel alerts={alerts} />
    </div>
  );
}