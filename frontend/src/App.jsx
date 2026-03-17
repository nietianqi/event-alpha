import { useEffect, useMemo, useState } from 'react';
import { api } from './services/api';
import DashboardHeader from './components/DashboardHeader';
import MarketSummaryGrid from './components/MarketSummaryGrid';
import EventFilters from './components/EventFilters';
import EventFeed from './components/EventFeed';
import EventDetailCard from './components/EventDetailCard';
import WorkbenchPanels from './components/WorkbenchPanels';
import StrategyAndPricing from './components/StrategyAndPricing';

const INITIAL_FILTERS = {
  market: 'ALL',
  category: 'ALL',
  rating: 'ALL',
  query: '',
};

const EMPTY_DATA = {
  items: [],
  facets: {
    markets: [],
    categories: [],
    ratings: [],
  },
};

export default function App() {
  const [dashboard, setDashboard] = useState(null);
  const [eventsPayload, setEventsPayload] = useState(EMPTY_DATA);
  const [selectedEventId, setSelectedEventId] = useState(null);
  const [selectedEvent, setSelectedEvent] = useState(null);
  const [calendar, setCalendar] = useState({ items: [] });
  const [watchlist, setWatchlist] = useState({ items: [] });
  const [brief, setBrief] = useState({ sections: [] });
  const [alerts, setAlerts] = useState({ channels: [], rules: [] });
  const [templates, setTemplates] = useState({ items: [] });
  const [filters, setFilters] = useState(INITIAL_FILTERS);
  const [loading, setLoading] = useState(true);
  const [eventsLoading, setEventsLoading] = useState(true);
  const [detailLoading, setDetailLoading] = useState(false);
  const [error, setError] = useState('');

  useEffect(() => {
    async function loadInitialData() {
      try {
        setLoading(true);
        const [dashboardData, calendarData, watchlistData, briefData, alertsData, templatesData] = await Promise.all([
          api.getDashboard(),
          api.getCalendar(),
          api.getWatchlist(),
          api.getBrief(),
          api.getAlerts(),
          api.getTemplates(),
        ]);
        setDashboard(dashboardData);
        setCalendar(calendarData);
        setWatchlist(watchlistData);
        setBrief(briefData);
        setAlerts(alertsData);
        setTemplates(templatesData);
      } catch (requestError) {
        setError(requestError.message || '初始化数据加载失败');
      } finally {
        setLoading(false);
      }
    }

    loadInitialData();
  }, []);

  useEffect(() => {
    async function loadEvents() {
      try {
        setEventsLoading(true);
        const payload = await api.getEvents(filters);
        setEventsPayload(payload);
        setSelectedEventId((currentId) => {
          if (currentId && payload.items.some((item) => item.id === currentId)) {
            return currentId;
          }
          return payload.items[0]?.id ?? null;
        });
      } catch (requestError) {
        setError(requestError.message || '事件流加载失败');
      } finally {
        setEventsLoading(false);
      }
    }

    loadEvents();
  }, [filters]);

  useEffect(() => {
    async function loadEventDetail() {
      if (!selectedEventId) {
        setSelectedEvent(null);
        return;
      }
      try {
        setDetailLoading(true);
        const detail = await api.getEvent(selectedEventId);
        setSelectedEvent(detail);
      } catch (requestError) {
        setError(requestError.message || '事件详情加载失败');
      } finally {
        setDetailLoading(false);
      }
    }

    loadEventDetail();
  }, [selectedEventId]);

  const selectedSummary = useMemo(
    () => eventsPayload.items.find((item) => item.id === selectedEventId) ?? null,
    [eventsPayload.items, selectedEventId]
  );

  const currentEvent = selectedEvent ?? selectedSummary;

  return (
    <div className="app-shell">
      <DashboardHeader platform={dashboard?.platform} metrics={dashboard?.heroMetrics ?? []} loading={loading} />

      {error ? <div className="notice-banner notice-error">{error}</div> : null}

      <div className="section-block">
        <div className="section-title-row">
          <div>
            <p className="eyebrow">四市场面板</p>
            <h2>事件总览</h2>
          </div>
          <div className="chip-row">
            {dashboard?.modules?.map((module) => (
              <span className="soft-chip" key={module.title}>
                {module.title}
              </span>
            ))}
          </div>
        </div>
        <MarketSummaryGrid
          marketCards={dashboard?.marketCards ?? []}
          categoryBreakdown={dashboard?.categoryBreakdown ?? []}
          topSignals={dashboard?.topSignals ?? []}
          loading={loading}
          onSelectEvent={setSelectedEventId}
        />
      </div>

      <div className="section-block">
        <div className="section-title-row align-start">
          <div>
            <p className="eyebrow">核心 Feed</p>
            <h2>事件流</h2>
          </div>
          <p className="section-copy">
            统一字段输出市场、代码、事件类型、来源、方向、置信度、风险标签和评分结果。
          </p>
        </div>

        <EventFilters
          facets={eventsPayload.facets}
          filters={filters}
          onChange={setFilters}
        />

        <div className="events-layout">
          <EventFeed
            items={eventsPayload.items}
            selectedEventId={selectedEventId}
            onSelect={setSelectedEventId}
            loading={eventsLoading}
          />
          <EventDetailCard event={currentEvent} loading={detailLoading} />
        </div>
      </div>

      <WorkbenchPanels
        calendar={calendar}
        watchlist={watchlist}
        brief={brief}
        alerts={alerts}
      />

      <StrategyAndPricing
        templates={templates.items}
        plans={dashboard?.plans ?? []}
      />
    </div>
  );
}