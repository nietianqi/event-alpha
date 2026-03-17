const SORT_BY_OPTIONS = [
  { code: 'score', label: 'Score' },
  { code: 'time', label: 'Time' },
];

const SORT_DIR_OPTIONS = [
  { code: 'desc', label: 'Desc' },
  { code: 'asc', label: 'Asc' },
];

const PAGE_SIZE_OPTIONS = [
  { code: '6', label: '6 / page' },
  { code: '12', label: '12 / page' },
  { code: '24', label: '24 / page' },
];

export default function EventFilters({ facets, filters, total, onChange, onReset }) {
  const marketOptions = facets.markets?.length ? facets.markets : [{ code: 'ALL', label: 'All Markets' }];
  const categoryOptions = facets.categories?.length ? facets.categories : [{ code: 'ALL', label: 'All Categories' }];
  const ratingOptions = facets.ratings?.length ? facets.ratings : [{ code: 'ALL', label: 'All Ratings' }];

  function updateFilter(key, value) {
    onChange({ [key]: value });
  }

  return (
    <div className="filter-toolbar">
      <div className="filter-group grow">
        <label htmlFor="event-query">Search</label>
        <input
          id="event-query"
          type="search"
          placeholder="Ticker, company, or event keyword"
          value={filters.query}
          onChange={(event) => updateFilter('query', event.target.value)}
        />
      </div>
      <div className="filter-group">
        <label htmlFor="market-filter">Market</label>
        <select id="market-filter" value={filters.market} onChange={(event) => updateFilter('market', event.target.value)}>
          {marketOptions.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <label htmlFor="category-filter">Category</label>
        <select id="category-filter" value={filters.category} onChange={(event) => updateFilter('category', event.target.value)}>
          {categoryOptions.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <label htmlFor="rating-filter">Rating</label>
        <select id="rating-filter" value={filters.rating} onChange={(event) => updateFilter('rating', event.target.value)}>
          {ratingOptions.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <label htmlFor="sort-by-filter">Sort By</label>
        <select id="sort-by-filter" value={filters.sortBy} onChange={(event) => updateFilter('sortBy', event.target.value)}>
          {SORT_BY_OPTIONS.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <label htmlFor="sort-dir-filter">Sort Dir</label>
        <select id="sort-dir-filter" value={filters.sortDir} onChange={(event) => updateFilter('sortDir', event.target.value)}>
          {SORT_DIR_OPTIONS.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <label htmlFor="page-size-filter">Page Size</label>
        <select id="page-size-filter" value={filters.limit} onChange={(event) => updateFilter('limit', event.target.value)}>
          {PAGE_SIZE_OPTIONS.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group filter-actions">
        <label>Actions</label>
        <button type="button" className="soft-action" onClick={onReset}>
          Reset Filters
        </button>
        <span className="filter-total">{total} matched events</span>
      </div>
    </div>
  );
}
