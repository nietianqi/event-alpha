# Codex Prompt #08 — Watchlist 提醒规则编辑器

## 任务目标
将 `WatchlistPanel` 中每条自选股记录从只读展示升级为**可交互提醒规则卡**，支持：
1. 展开/折叠内联编辑区（accordion 样式）
2. 设置**目标价**（price target）+ **评级阈值**（minimum rating）
3. 切换**事件提醒**开关（toggle）
4. 保存后在卡头部显示设置摘要 badge

---

## 仓库上下文

- **修改文件**：`frontend/src/components/WorkbenchPanels.jsx`（仅 `WatchlistPanel` export）
- Tailwind CSS v3，无新增依赖
- 所有数据状态保留在 `WatchlistPanel` 内部（`useState`），不上传后端

---

## Alert Rule 数据结构（纯前端状态）

```ts
interface AlertRule {
  priceTarget: string    // 数字字符串，空字符串表示未设置
  minRating: string      // 'A' | 'B' | 'C' | 'D' | 'ALL'
  notifyEvent: boolean   // 是否推送新事件提醒
}
```

初始值（每条自选股共享同一默认值）：
```js
const DEFAULT_RULE = { priceTarget: '', minRating: 'ALL', notifyEvent: true }
```

---

## 状态设计

```js
// WatchlistPanel 组件内
const [expandedId, setExpandedId] = useState(null)   // 当前展开的 item.id
const [rules, setRules] = useState(() =>
  Object.fromEntries((watchlist?.items ?? []).map((item) => [item.id, { ...DEFAULT_RULE }]))
)

// 读取规则时使用此 helper，避免 watchlist 新增项没有初始 rule 时崩溃
function getRule(id) {
  return rules[id] ?? DEFAULT_RULE
}

function updateRule(id, patch) {
  // 使用 DEFAULT_RULE 兜底，防止 prev[id] 为 undefined（新增自选股场景）
  setRules((prev) => ({ ...prev, [id]: { ...DEFAULT_RULE, ...prev[id], ...patch } }))
}
```

---

## 评级选项常量

```js
const RATING_OPTIONS = [
  { value: 'ALL', label: '全部评级' },
  { value: 'A',   label: 'A 及以上' },
  { value: 'B',   label: 'B 及以上' },
  { value: 'C',   label: 'C 及以上' },
]
```

---

## UI 规范：单条自选股卡

```
┌──────────────────────────────────────────────────────────┐
│ 软银集团 · 9984.T       [暴露分: 82]  [展开/折叠 ▼]    │
│ 日本 · 管理层增持策略                                    │
│ [触发: 管理层增持] [并购]                                │
│ ─ ─ ─ ─ ─ ─ ─ ─（展开后显示）─ ─ ─ ─ ─ ─ ─ ─ ─ ─ │
│   目标价 [$______]   最低评级 [select▼]                 │
│   事件推送 [toggle]                                      │
│   [保存提醒规则]                                         │
└──────────────────────────────────────────────────────────┘
```

### 规则摘要 Badge（rule 有非默认值时显示在卡头部）

```jsx
// 判断是否有已配置的规则
function hasRule(rule) {
  return rule.priceTarget !== '' || rule.minRating !== 'ALL' || !rule.notifyEvent
}
```

当 `hasRule(rule)` 为 true，在 `<strong>{item.companyName}</strong>` 后显示：

```jsx
{hasRule(getRule(item.id)) && (
  <span className="ml-2 text-xs bg-blue-50 text-blue-600 border border-blue-200 rounded-full px-2 py-0.5">
    已设提醒
  </span>
)}
```

### 展开区 JSX（仅当 `expandedId === item.id` 时渲染）

```jsx
<div className="mt-3 pt-3 border-t border-slate-100 space-y-3">
  {/* 目标价 */}
  <div className="flex items-center gap-3">
    <label className="text-xs text-slate-500 w-16 shrink-0">目标价</label>
    <div className="flex items-center gap-1.5">
      <span className="text-xs text-slate-400">$</span>
      <input
        type="number"
        min="0"
        step="0.01"
        placeholder="未设置"
        value={getRule(item.id).priceTarget}
        onChange={(e) => updateRule(item.id, { priceTarget: e.target.value })}
        className="w-28 px-2 py-1.5 text-xs border border-slate-300 rounded-lg bg-white focus:outline-none focus:ring-2 focus:ring-blue-500"
      />
    </div>
  </div>

  {/* 最低评级 */}
  <div className="flex items-center gap-3">
    <label className="text-xs text-slate-500 w-16 shrink-0">最低评级</label>
    <select
      value={getRule(item.id).minRating}
      onChange={(e) => updateRule(item.id, { minRating: e.target.value })}
      className="px-2 py-1.5 text-xs border border-slate-300 rounded-lg bg-white focus:outline-none focus:ring-2 focus:ring-blue-500"
    >
      {RATING_OPTIONS.map((opt) => (
        <option key={opt.value} value={opt.value}>{opt.label}</option>
      ))}
    </select>
  </div>

  {/* 事件推送开关 */}
  <div className="flex items-center gap-3">
    <label className="text-xs text-slate-500 w-16 shrink-0">事件推送</label>
    <button
      type="button"
      role="switch"
      aria-checked={getRule(item.id).notifyEvent}
      onClick={() => updateRule(item.id, { notifyEvent: !getRule(item.id).notifyEvent })}
      className={`relative inline-flex h-5 w-9 items-center rounded-full transition-colors ${
        getRule(item.id).notifyEvent ? 'bg-blue-600' : 'bg-slate-300'
      }`}
    >
      <span className={`inline-block h-4 w-4 transform rounded-full bg-white shadow transition-transform ${
        getRule(item.id).notifyEvent ? 'translate-x-4' : 'translate-x-0.5'
      }`} />
    </button>
    <span className="text-xs text-slate-400">
      {getRule(item.id).notifyEvent ? '开启' : '关闭'}
    </span>
  </div>

  {/* 保存按钮（目前仅 console.log，预留 API 调用位置） */}
  <button
    type="button"
    onClick={() => {
      console.log('save rule', item.id, getRule(item.id))
      setExpandedId(null)
    }}
    className="w-full py-1.5 text-xs font-medium bg-blue-600 hover:bg-blue-700 text-white rounded-lg transition-colors"
  >
    保存提醒规则
  </button>
</div>
```

### 展开/折叠按钮（放在每卡右侧）

```jsx
<button
  type="button"
  onClick={() => setExpandedId((prev) => prev === item.id ? null : item.id)}
  className="shrink-0 text-xs text-slate-400 hover:text-blue-500 transition-colors px-1.5 py-0.5"
  aria-expanded={expandedId === item.id}
>
  {expandedId === item.id ? '收起 ▲' : '设置提醒 ▼'}
</button>
```

---

## 完整改造后的 WatchlistPanel 结构

```jsx
export function WatchlistPanel({ watchlist }) {
  const [expandedId, setExpandedId] = useState(null)
  const [rules, setRules] = useState(() =>
    Object.fromEntries((watchlist?.items ?? []).map((item) => [item.id, { ...DEFAULT_RULE }]))
  )

  function getRule(id) {
    return rules[id] ?? DEFAULT_RULE
  }

  function updateRule(id, patch) {
    setRules((prev) => ({ ...prev, [id]: { ...DEFAULT_RULE, ...prev[id], ...patch } }))
  }

  return (
    <section className="bg-white rounded-xl border border-slate-200 shadow-sm p-5">
      <div className="flex justify-between items-center mb-4">
        <h3 className="text-base font-semibold text-slate-900">
          {watchlist?.title ?? '自选股'}
        </h3>
        <span className="text-xs bg-slate-100 text-slate-500 rounded-full px-2.5 py-0.5">
          研究工作台
        </span>
      </div>

      <div className="divide-y divide-slate-100">
        {(watchlist?.items ?? []).map((item) => (
          <div key={item.id} className="py-3">
            {/* 卡头部 */}
            <div className="flex justify-between items-start gap-2">
              <div className="flex-1 min-w-0">
                <div className="flex items-center gap-2 flex-wrap">
                  <strong className="text-sm font-semibold text-slate-900">
                    {item.companyName} · {item.ticker}
                  </strong>
                  {hasRule(getRule(item.id)) && (
                    <span className="text-xs bg-blue-50 text-blue-600 border border-blue-200 rounded-full px-2 py-0.5">
                      已设提醒
                    </span>
                  )}
                </div>
                <p className="text-xs text-slate-500 mt-0.5">
                  {item.market?.label ?? item.market} · {item.thesis}
                </p>
                <div className="flex flex-wrap gap-1.5 mt-1.5">
                  {item.triggers.map((trigger) => (
                    <span key={trigger} className="text-xs bg-blue-50 text-blue-600 rounded-full px-2 py-0.5">
                      {trigger}
                    </span>
                  ))}
                </div>
              </div>

              <div className="shrink-0 flex flex-col items-end gap-1">
                <span className="text-sm font-bold text-blue-600">{item.exposureScore}</span>
                <span className="text-xs text-slate-400">暴露分</span>
                {/* 展开按钮 */}
                <button
                  type="button"
                  onClick={() => setExpandedId((prev) => prev === item.id ? null : item.id)}
                  className="text-xs text-slate-400 hover:text-blue-500 transition-colors mt-1"
                  aria-expanded={expandedId === item.id}
                >
                  {expandedId === item.id ? '收起 ▲' : '设提醒 ▼'}
                </button>
              </div>
            </div>

            {/* 内联编辑区（展开时）— 完整 JSX，与上方"展开区 JSX"段落完全一致 */}
            {expandedId === item.id && (
              <div className="mt-3 pt-3 border-t border-slate-100 space-y-3">
                <div className="flex items-center gap-3">
                  <label className="text-xs text-slate-500 w-16 shrink-0">目标价</label>
                  <div className="flex items-center gap-1.5">
                    <span className="text-xs text-slate-400">$</span>
                    <input
                      type="number"
                      min="0"
                      step="0.01"
                      placeholder="未设置"
                      value={getRule(item.id).priceTarget}
                      onChange={(e) => updateRule(item.id, { priceTarget: e.target.value })}
                      className="w-28 px-2 py-1.5 text-xs border border-slate-300 rounded-lg bg-white focus:outline-none focus:ring-2 focus:ring-blue-500"
                    />
                  </div>
                </div>
                <div className="flex items-center gap-3">
                  <label className="text-xs text-slate-500 w-16 shrink-0">最低评级</label>
                  <select
                    value={getRule(item.id).minRating}
                    onChange={(e) => updateRule(item.id, { minRating: e.target.value })}
                    className="px-2 py-1.5 text-xs border border-slate-300 rounded-lg bg-white focus:outline-none focus:ring-2 focus:ring-blue-500"
                  >
                    {RATING_OPTIONS.map((opt) => (
                      <option key={opt.value} value={opt.value}>{opt.label}</option>
                    ))}
                  </select>
                </div>
                <div className="flex items-center gap-3">
                  <label className="text-xs text-slate-500 w-16 shrink-0">事件推送</label>
                  <button
                    type="button"
                    role="switch"
                    aria-checked={getRule(item.id).notifyEvent}
                    onClick={() => updateRule(item.id, { notifyEvent: !getRule(item.id).notifyEvent })}
                    className={`relative inline-flex h-5 w-9 items-center rounded-full transition-colors ${
                      getRule(item.id).notifyEvent ? 'bg-blue-600' : 'bg-slate-300'
                    }`}
                  >
                    <span className={`inline-block h-4 w-4 transform rounded-full bg-white shadow transition-transform ${
                      getRule(item.id).notifyEvent ? 'translate-x-4' : 'translate-x-0.5'
                    }`} />
                  </button>
                  <span className="text-xs text-slate-400">
                    {getRule(item.id).notifyEvent ? '开启' : '关闭'}
                  </span>
                </div>
                <button
                  type="button"
                  onClick={() => {
                    console.log('save rule', item.id, getRule(item.id))
                    setExpandedId(null)
                  }}
                  className="w-full py-1.5 text-xs font-medium bg-blue-600 hover:bg-blue-700 text-white rounded-lg transition-colors"
                >
                  保存提醒规则
                </button>
              </div>
            )}
          </div>
        ))}
      </div>
    </section>
  )
}
```

---

## 验收标准

- [ ] 每条自选股右侧有「设提醒 ▼」按钮
- [ ] 点击展开内联编辑区（accordion，同时最多展开 1 条）
- [ ] 目标价 input：数字输入，placeholder「未设置」
- [ ] 最低评级 select：4 个选项
- [ ] 事件推送 toggle：蓝/灰切换动画，aria-checked 正确
- [ ] 点击「保存提醒规则」→ console.log 输出规则 → 折叠该条
- [ ] 保存后卡头部显示「已设提醒」蓝色 badge
- [ ] 重新展开可继续编辑已保存的规则（状态保留）
- [ ] 移动端（375px）布局正常
- [ ] `npm run build` 无报错
