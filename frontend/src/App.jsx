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
  sortBy: 'score',
  sortDir: 'desc',
  limit: '12',
  offset: '0',
};

const EMPTY_DATA = {
  items: [],
  total: 0,
  paging: {
    limit: 12,
    offset: 0,
    returned: 0,
    hasNext: false,
  },
  sort: {
    sortBy: 'score',
    sortDir: 'desc',
  },
  facets: {
    markets: [],
    categories: [],
    ratings: [],
  },
};

function useDebouncedValue(value, delayMs) {
  const [debouncedValue, setDebouncedValue] = useState(value);

  useEffect(() => {
    const timerId = setTimeout(() => setDebouncedValue(value), delayMs);
    return () => clearTimeout(timerId);
  }, [value, delayMs]);

  return debouncedValue;
}

function isAbortError(error) {
  return error && error.name === 'AbortError';
}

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

  const debouncedQuery = useDebouncedValue(filters.query, 300);

  const requestFilters = useMemo(
    () => ({ ...filters, query: debouncedQuery }),
    [filters, debouncedQuery]
  );

  useEffect(() => {
    const controller = new AbortController();

    async function loadInitialData() {
      try {
        setLoading(true);
        const [dashboardData, calendarData, watchlistData, briefData, alertsData, templatesData] = await Promise.all([
          api.getDashboard(controller.signal),
          api.getCalendar(controller.signal),
          api.getWatchlist(controller.signal),
          api.getBrief(controller.signal),
          api.getAlerts(controller.signal),
          api.getTemplates(controller.signal),
        ]);
        setDashboard(dashboardData);
        setCalendar(calendarData);
        setWatchlist(watchlistData);
        setBrief(briefData);
        setAlerts(alertsData);
        setTemplates(templatesData);
        setError('');
      } catch (requestError) {
        if (!isAbortError(requestError)) {
          setError(requestError.message || 'Failed to load dashboard data');
        }
      } finally {
        setLoading(false);
      }
    }

    loadInitialData();
    return () => controller.abort();
  }, []);

  useEffect(() => {
    const controller = new AbortController();

    async function loadEvents() {
      try {
        setEventsLoading(true);
        const payload = await api.getEvents(requestFilters, controller.signal);
        setEventsPayload(payload);
        setSelectedEventId((currentId) => {
          if (currentId && payload.items.some((item) => item.id === currentId)) {
            return currentId;
          }
          return payload.items[0]?.id ?? null;
        });
        setError('');
      } catch (requestError) {
        if (!isAbortError(requestError)) {
          setError(requestError.message || 'Failed to load event feed');
        }
      } finally {
        setEventsLoading(false);
      }
    }

    loadEvents();
    return () => controller.abort();
  }, [requestFilters]);

  useEffect(() => {
    if (!selectedEventId) {
      setSelectedEvent(null);
      return undefined;
    }

    const controller = new AbortController();

    async function loadEventDetail() {
      try {
        setDetailLoading(true);
        const detail = await api.getEvent(selectedEventId, controller.signal);
        setSelectedEvent(detail);
        setError('');
      } catch (requestError) {
        if (!isAbortError(requestError)) {
          setError(requestError.message || 'Failed to load event detail');
        }
      } finally {
        setDetailLoading(false);
      }
    }

    loadEventDetail();
    return () => controller.abort();
  }, [selectedEventId]);

  const selectedSummary = useMemo(
    () => eventsPayload.items.find((item) => item.id === selectedEventId) ?? null,
    [eventsPayload.items, selectedEventId]
  );

  const currentEvent = selectedEvent ?? selectedSummary;

  function handleFiltersChange(patch) {
    setFilters((current) => {
      const next = { ...current, ...patch };
      const touchedMainFilters =
        patch.market !== undefined ||
        patch.category !== undefined ||
        patch.rating !== undefined ||
        patch.query !== undefined ||
        patch.sortBy !== undefined ||
        patch.sortDir !== undefined ||
        patch.limit !== undefined;

      if (touchedMainFilters && patch.offset === undefined) {
        next.offset = '0';
      }
      return next;
    });
  }

  function goToPreviousPage() {
    setFilters((current) => {
      const limit = Number.parseInt(current.limit, 10) || 12;
      const offset = Number.parseInt(current.offset, 10) || 0;
      return {
        ...current,
        offset: String(Math.max(0, offset - limit)),
      };
    });
  }

  function goToNextPage() {
    setFilters((current) => {
      const limit = Number.parseInt(current.limit, 10) || 12;
      const offset = Number.parseInt(current.offset, 10) || 0;
      return {
        ...current,
        offset: String(offset + limit),
      };
    });
  }

  function resetFilters() {
    setFilters(INITIAL_FILTERS);
  }

  const paging = eventsPayload.paging ?? EMPTY_DATA.paging;

  return (
    <div className="app-shell">
      <DashboardHeader platform={dashboard?.platform} metrics={dashboard?.heroMetrics ?? []} loading={loading} />

      {error ? <div className="notice-banner notice-error">{error}</div> : null}

      <div className="section-block">
        <div className="section-title-row">
          <div>
            <p className="eyebrow">Market Overview</p>
            <h2>Event Summary</h2>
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
            <p className="eyebrow">Core Feed</p>
            <h2>Event Stream</h2>
          </div>
          <p className="section-copy">
            Unified fields for market, ticker, event type, source, direction, confidence, risk tags, and score.
          </p>
        </div>

        <EventFilters
          facets={eventsPayload.facets}
          filters={filters}
          total={eventsPayload.total}
          onChange={handleFiltersChange}
          onReset={resetFilters}
        />

        <div className="events-layout">
          <EventFeed
            items={eventsPayload.items}
            selectedEventId={selectedEventId}
            onSelect={setSelectedEventId}
            loading={eventsLoading}
            total={eventsPayload.total}
            paging={paging}
            onPreviousPage={goToPreviousPage}
            onNextPage={goToNextPage}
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
