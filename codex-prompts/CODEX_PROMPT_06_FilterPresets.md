# Codex Prompt #06 — EventFilters 快速时间预设 + 日期范围

## 任务目标
在现有 EventFilters 工具栏的**搜索框下方**增加一行：
- 5 个快速时间预设芯片（今日 / 近 3 天 / 本周 / 本月 / 全部）
- 2 个原生 `<input type="date">` 自定义范围选择器（起始日 / 截止日）

自定义范围选择后，预设芯片自动取消选中（显示「自定义」高亮）。
选中任意预设后，日期输入框自动填入对应日期范围。

---

## 仓库上下文

- **修改文件**：`frontend/src/components/EventFilters.jsx`
- **修改文件**：`frontend/src/services/api.js` — **禁止修改**
- Tailwind CSS v3，无新增依赖

---

## Filter 数据结构变更

在现有 `filters` 对象中新增 2 个字段（App.jsx 的 `INITIAL_FILTERS` 也需对应增加）：

```js
// App.jsx INITIAL_FILTERS 新增（变量名是 INITIAL_FILTERS，不是 DEFAULT_FILTERS）：
dateFrom: '',   // ISO date string 'YYYY-MM-DD'，空字符串表示不限
dateTo: '',     // ISO date string 'YYYY-MM-DD'，空字符串表示不限
```

> **注意**：`dateFrom`/`dateTo` 只做前端过滤，**不发送给 API**。

---

## 时间预设常量

```js
// EventFilters.jsx 顶部
const DATE_PRESETS = [
  { id: 'today',   label: '今日',   days: 0  },
  { id: '3days',   label: '近3天',  days: 3  },
  { id: 'week',    label: '本周',   days: 7  },
  { id: 'month',   label: '本月',   days: 30 },
  { id: 'all',     label: '全部',   days: -1 },
]
```

---

## 预设计算逻辑

```js
function applyPreset(preset) {
  if (preset.days === -1) {
    onChange({ dateFrom: '', dateTo: '' })
    return
  }
  const today = new Date()
  const from = new Date()
  from.setDate(today.getDate() - preset.days)
  onChange({
    dateFrom: from.toISOString().slice(0, 10),
    dateTo: today.toISOString().slice(0, 10),
  })
}
```

---

## 当前激活预设判断

```js
function activePresetId(dateFrom, dateTo) {
  if (!dateFrom && !dateTo) return 'all'
  const today = new Date().toISOString().slice(0, 10)
  if (dateFrom === today && dateTo === today) return 'today'
  for (const p of DATE_PRESETS) {
    if (p.days <= 0) continue
    const from = new Date()
    from.setDate(from.getDate() - p.days)
    if (dateFrom === from.toISOString().slice(0, 10) && dateTo === today) return p.id
  }
  return 'custom'  // 不匹配任何预设时
}
```

---

## UI 规范

### 快速预设行（插入搜索框 `<div>` 之后，market `<div>` 之前）

```jsx
{/* 快速时间预设 — sm:col-span-2 lg:col-span-8 */}
<div className="sm:col-span-2 lg:col-span-8 flex flex-wrap items-center gap-2">
  {DATE_PRESETS.map((preset) => {
    const isActive = activePresetId(filters.dateFrom, filters.dateTo) === preset.id
    return (
      <button
        key={preset.id}
        type="button"
        onClick={() => applyPreset(preset)}
        className={`text-xs px-3 py-1.5 rounded-full border transition-colors ${
          isActive
            ? 'bg-blue-600 text-white border-blue-600'
            : 'bg-white text-slate-600 border-slate-300 hover:border-blue-400 hover:text-blue-600'
        }`}
      >
        {preset.label}
      </button>
    )
  })}

  {/* 分隔线 */}
  <span className="text-slate-300 hidden sm:inline">|</span>

  {/* 自定义日期范围 */}
  <div className="flex items-center gap-1.5">
    <input
      type="date"
      value={filters.dateFrom}
      onChange={(e) => onChange({ dateFrom: e.target.value })}
      className="text-xs px-2 py-1.5 border border-slate-300 rounded-lg bg-white text-slate-700 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-blue-500"
    />
    <span className="text-xs text-slate-400">—</span>
    <input
      type="date"
      value={filters.dateTo}
      onChange={(e) => onChange({ dateTo: e.target.value })}
      className="text-xs px-2 py-1.5 border border-slate-300 rounded-lg bg-white text-slate-700 focus:outline-none focus:ring-2 focus:ring-blue-500 focus:border-blue-500"
    />
  </div>
</div>
```

---

## App.jsx 修改

### 1. `INITIAL_FILTERS` 增加字段

```js
const INITIAL_FILTERS = {
  market: 'ALL',
  category: 'ALL',
  rating: 'ALL',
  query: '',
  sortBy: 'score',
  sortDir: 'desc',
  limit: '12',
  offset: '0',
  dateFrom: '',   // ← 新增
  dateTo: '',     // ← 新增
}
```

### 2. `requestFilters` 重构 — 关键：排除 dateFrom/dateTo

> **⚠️ 必须做这一步**：`filters` 对象改变时（包括 `dateFrom`/`dateTo` 变化），`requestFilters` 的 `useMemo` 会重新计算。若不显式排除这两个字段，日期切换会触发不必要的 API 请求。

将 App.jsx 中原有的：
```js
const requestFilters = useMemo(() => ({ ...filters, query: debouncedQuery }), [filters, debouncedQuery])
```

改为（明确列出所有 API 字段，不含 dateFrom/dateTo）：
```js
const requestFilters = useMemo(
  () => ({
    market: filters.market,
    category: filters.category,
    rating: filters.rating,
    sortBy: filters.sortBy,
    sortDir: filters.sortDir,
    limit: filters.limit,
    offset: filters.offset,
    query: debouncedQuery,
  }),
  [
    filters.market,
    filters.category,
    filters.rating,
    filters.sortBy,
    filters.sortDir,
    filters.limit,
    filters.offset,
    debouncedQuery,
  ]
)
```

### 3. EventsTab.jsx — client-side 过滤

```js
// EventsTab.jsx 顶部，import 区下方
import { useMemo } from 'react'

// EventsTab 组件内，EventFeed 渲染前
const filteredItems = useMemo(() => {
  const { dateFrom, dateTo } = filters
  if (!dateFrom && !dateTo) return eventsPayload.items
  return eventsPayload.items.filter((item) => {
    const d = item.publishedAt?.slice(0, 10) ?? ''
    if (dateFrom && d < dateFrom) return false
    if (dateTo && d > dateTo) return false
    return true
  })
}, [eventsPayload.items, filters.dateFrom, filters.dateTo])
```

将 `<EventFeed items={eventsPayload.items} ...>` 改为 `<EventFeed items={filteredItems} ...>`。

---

## 修改文件清单

| 文件 | 变更 |
|------|------|
| `EventFilters.jsx` | 新增预设行 + 日期 input + 2 个辅助函数 |
| `App.jsx` | INITIAL_FILTERS 新增 dateFrom/dateTo；requestFilters 改为显式字段列表 |
| `EventsTab.jsx` | useMemo 过滤逻辑 + 传 filteredItems |

---

## 验收标准

- [ ] 5 个预设芯片显示在过滤栏第二行
- [ ] 点击「今日」→ dateFrom/dateTo 均设为今天 → 芯片高亮蓝色
- [ ] 点击「全部」→ dateFrom/dateTo 清空 → 「全部」高亮
- [ ] 手动修改日期 input → 不匹配任何预设 → 所有预设芯片均不高亮
- [ ] EventFeed 列表根据日期范围正确过滤
- [ ] 重置按钮点击后 dateFrom/dateTo 清空，「全部」高亮
- [ ] 移动端（375px）预设芯片换行不溢出
- [ ] `npm run build` 无报错
