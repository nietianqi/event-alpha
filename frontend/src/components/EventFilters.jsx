export default function EventFilters({ facets, filters, onChange }) {
  function updateFilter(key, value) {
    onChange((current) => ({ ...current, [key]: value }));
  }

  return (
    <div className="filter-toolbar">
      <div className="filter-group grow">
        <label>搜索</label>
        <input
          type="search"
          placeholder="股票、公司名、事件关键词"
          value={filters.query}
          onChange={(event) => updateFilter('query', event.target.value)}
        />
      </div>
      <div className="filter-group">
        <label>市场</label>
        <select value={filters.market} onChange={(event) => updateFilter('market', event.target.value)}>
          {facets.markets.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <label>类型</label>
        <select value={filters.category} onChange={(event) => updateFilter('category', event.target.value)}>
          {facets.categories.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
      <div className="filter-group">
        <label>等级</label>
        <select value={filters.rating} onChange={(event) => updateFilter('rating', event.target.value)}>
          {facets.ratings.map((option) => (
            <option key={option.code} value={option.code}>{option.label}</option>
          ))}
        </select>
      </div>
    </div>
  );
}