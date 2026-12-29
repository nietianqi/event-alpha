# Codex Prompt #07 — 日历月视图（Calendar Grid View）

## 任务目标
为 `CalendarTab` 添加**月视图切换**：
- 默认保留现有**列表视图**（`<CalendarList>`）
- 新增**月格视图**（纯前端 SVG-free 纯 Tailwind 日历格）
- 右上角切换按钮（列表图标 / 格子图标）

---

## 仓库上下文

- **修改文件**：`frontend/src/components/tabs/CalendarTab.jsx`
- **新建文件**：`frontend/src/components/CalendarGridView.jsx`
- Tailwind CSS v3，无新增依赖，无外部日历库

---

## CalendarGridView 规范

### 文件：`frontend/src/components/CalendarGridView.jsx`

#### Props

```ts
interface Props {
  calendar: {
    items: Array<{
      id: string
      title: string
      date: string    // 'YYYY-MM-DD'
      ticker: string
      market: { label: string }
      kind: string
      status: string
    }>
    today: string    // 显示用，如 '2026-03-17'
  }
}
```

#### 状态

```js
const [viewYear, setViewYear] = useState(() => new Date().getFullYear())
const [viewMonth, setViewMonth] = useState(() => new Date().getMonth()) // 0-indexed
```

#### 月份计算辅助函数（在组件外部定义）

```js
// 返回该月第一天是周几（0=周日...6=周六）
function firstDayOfMonth(year, month) {
  return new Date(year, month, 1).getDay()
}
// 返回该月天数
function daysInMonth(year, month) {
  return new Date(year, month + 1, 0).getDate()
}
// 将 calendar.items 按日期分组为 Map<string, item[]>
function groupByDate(items) {
  const map = new Map()
  for (const item of items) {
    const key = item.date
    if (!map.has(key)) map.set(key, [])
    map.get(key).push(item)
  }
  return map
}
```

#### 状态颜色 lookup（在组件外部）

```js
const STATUS_DOT = {
  '确认':   'bg-blue-500',
  '预期':   'bg-amber-400',
  '已发布': 'bg-green-500',
}
const STATUS_DOT_DEFAULT = 'bg-slate-400'
```

#### UI 结构

```
┌─────────────────────────────────────────────────────────┐
│  ← 2026年3月 →                                          │
│─────────────────────────────────────────────────────────│
│  日  一  二  三  四  五  六                              │
│─────────────────────────────────────────────────────────│
│  格子区（最多 6 行 × 7 列）                              │
│  每格：日期数字（灰/蓝今天）+ 事件小点（≤3个，多余 +N） │
└─────────────────────────────────────────────────────────┘
```

#### 月份头部

```jsx
<div className="flex items-center justify-between px-4 py-3 border-b border-slate-100">
  <button type="button" onClick={() => prevMonth()} className="p-1.5 rounded hover:bg-slate-100 text-slate-500 text-lg leading-none">‹</button>
  <span className="text-sm font-semibold text-slate-800">
    {viewYear}年{viewMonth + 1}月
  </span>
  <button type="button" onClick={() => nextMonth()} className="p-1.5 rounded hover:bg-slate-100 text-slate-500 text-lg leading-none">›</button>
</div>
```

`prevMonth` / `nextMonth`：
```js
function prevMonth() {
  if (viewMonth === 0) { setViewYear((y) => y - 1); setViewMonth(11) }
  else setViewMonth((m) => m - 1)
}
function nextMonth() {
  if (viewMonth === 11) { setViewYear((y) => y + 1); setViewMonth(0) }
  else setViewMonth((m) => m + 1)
}
```

#### 星期表头

```jsx
const WEEKDAYS = ['日', '一', '二', '三', '四', '五', '六']
<div className="grid grid-cols-7 text-center">
  {WEEKDAYS.map((d) => (
    <div key={d} className="py-2 text-xs text-slate-400 font-medium">{d}</div>
  ))}
</div>
```

#### 日格渲染

```jsx
// 计算偏移量 + 总格子数
const firstDay = firstDayOfMonth(viewYear, viewMonth)
const totalDays = daysInMonth(viewYear, viewMonth)
const cells = [] // 长度 = firstDay + totalDays，前 firstDay 个是空格

// 今天的 ISO 字符串
const todayStr = new Date().toISOString().slice(0, 10)

<div className="grid grid-cols-7">
  {/* 前置空格 */}
  {Array.from({ length: firstDay }).map((_, i) => (
    <div key={`empty-${i}`} className="min-h-[64px] border-t border-slate-100" />
  ))}

  {/* 日格 */}
  {Array.from({ length: totalDays }, (_, i) => i + 1).map((day) => {
    const dateStr = `${viewYear}-${String(viewMonth + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`
    const dayEvents = byDate.get(dateStr) ?? []
    const isToday = dateStr === todayStr
    const visible = dayEvents.slice(0, 3)
    const overflow = dayEvents.length - 3

    return (
      <div key={day} className="min-h-[64px] border-t border-slate-100 p-1.5 flex flex-col gap-1">
        <span className={`text-xs font-medium w-6 h-6 flex items-center justify-center rounded-full self-end ${
          isToday ? 'bg-blue-600 text-white' : 'text-slate-600'
        }`}>
          {day}
        </span>
        <div className="flex flex-wrap gap-0.5">
          {visible.map((ev) => (
            <span
              key={ev.id}
              title={`${ev.title} · ${ev.ticker}`}
              className={`w-2 h-2 rounded-full ${STATUS_DOT[ev.status] ?? STATUS_DOT_DEFAULT}`}
            />
          ))}
          {overflow > 0 && (
            <span className="text-[9px] text-slate-400 leading-none self-center">+{overflow}</span>
          )}
        </div>
        {visible.length > 0 && (
          <p className="text-[9px] text-slate-500 leading-tight truncate">{visible[0].title}</p>
        )}
      </div>
    )
  })}
</div>
```

#### useMemo 缓存 byDate

```js
const byDate = useMemo(
  () => groupByDate(calendar?.items ?? []),
  [calendar?.items]
)
```

---

## CalendarTab.jsx 修改

```jsx
import { useState } from 'react'
import { CalendarList } from '../WorkbenchPanels'
import CalendarGridView from '../CalendarGridView'

export default function CalendarTab({ calendar, loading }) {
  const [viewMode, setViewMode] = useState('list')  // 'list' | 'grid'

  return (
    <div className="max-w-3xl">
      {/* 头部（保留原有，增加切换按钮） */}
      <div className="flex items-end justify-between mb-5">
        <div>
          <span className="text-xs font-semibold text-blue-600 uppercase tracking-widest">Schedule</span>
          <h1 className="text-xl font-semibold text-slate-900 mt-1">事件日历</h1>
          <p className="text-sm text-slate-500 mt-1">跟踪即将发生的重要事件与催化剂</p>
        </div>
        {/* 视图切换 */}
        <div className="flex border border-slate-300 rounded-lg overflow-hidden text-sm">
          <button
            type="button"
            onClick={() => setViewMode('list')}
            className={`px-3 py-1.5 transition-colors ${viewMode === 'list' ? 'bg-blue-600 text-white' : 'bg-white text-slate-500 hover:bg-slate-50'}`}
            title="列表视图"
          >
            ☰
          </button>
          <button
            type="button"
            onClick={() => setViewMode('grid')}
            className={`px-3 py-1.5 border-l border-slate-300 transition-colors ${viewMode === 'grid' ? 'bg-blue-600 text-white' : 'bg-white text-slate-500 hover:bg-slate-50'}`}
            title="月格视图"
          >
            ⊞
          </button>
        </div>
      </div>

      {loading ? (
        <div className="bg-white rounded-xl border border-dashed border-slate-300 p-8 text-center text-slate-400 text-sm">
          正在加载日历数据…
        </div>
      ) : viewMode === 'list' ? (
        <CalendarList calendar={calendar} />
      ) : (
        <div className="bg-white rounded-xl border border-slate-200 shadow-sm overflow-hidden">
          <CalendarGridView calendar={calendar} />
        </div>
      )}
    </div>
  )
}
```

---

## 验收标准

- [ ] 右上角切换按钮：列表/月格两种视图
- [ ] 月格视图显示正确的月份格子（周日起始）
- [ ] 今天日期数字显示蓝色圆背景
- [ ] 有事件的日期显示彩色小圆点（≤3 个 + 数字溢出）
- [ ] 鼠标 hover 小圆点显示 tooltip（title 属性）
- [ ] 上 / 下个月箭头翻页正确（跨年处理）
- [ ] loading 状态正常
- [ ] 移动端（375px）格子不溢出
- [ ] `npm run build` 无报错
