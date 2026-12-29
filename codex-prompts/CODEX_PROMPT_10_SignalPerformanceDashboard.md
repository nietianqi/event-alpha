# Codex Prompt #10 — 信号历史表现面板（Signal Performance Dashboard）

## 任务目标
在 **Dashboard Tab** 底部新增一个**信号历史表现**卡片，展示：
1. 按事件分类的胜率统计（横向进度条）
2. 按评级分组的平均收益（4 个数字块）
3. 信号总数摘要（已发布 / A 级占比 / 平均评分）

全部使用 **Mock 静态数据**，无 API 调用。

---

## 仓库上下文

- **新建文件**：`frontend/src/components/SignalPerformancePanel.jsx`
- **修改文件**：`frontend/src/components/tabs/DashboardTab.jsx`（底部追加该组件）
- Tailwind CSS v3，无新增依赖，无 canvas/d3/chart 库

---

## Mock 数据（组件内部定义）

```js
// SignalPerformancePanel.jsx 顶部
const CATEGORY_STATS = [
  { category: '管理层增持 / 回购', total: 142, wins: 108, avgReturn: '+8.4%' },
  { category: '并购 / 要约收购',   total: 87,  wins: 61,  avgReturn: '+14.2%' },
  { category: '财报超预期',        total: 203, wins: 134, avgReturn: '+5.7%' },
  { category: '特别分红',          total: 56,  wins: 40,  avgReturn: '+3.1%' },
  { category: '再融资 / 可转债',   total: 74,  wins: 31,  avgReturn: '-2.3%' },
  { category: '监管 / 诉讼解决',   total: 38,  wins: 25,  avgReturn: '+6.8%' },
]

const RATING_RETURNS = [
  { rating: 'A', avgReturn: '+11.3%', count: 89,  color: 'text-green-600' },
  { rating: 'B', avgReturn: '+6.8%',  count: 213, color: 'text-blue-600'  },
  { rating: 'C', avgReturn: '+1.2%',  count: 178, color: 'text-amber-600' },
  { rating: 'D', avgReturn: '-3.5%',  count: 44,  color: 'text-red-500'   },
]

const SUMMARY = {
  totalSignals: 524,
  aRatingPct: '17%',
  avgScore: 71.4,
  dataRange: '2022.01 — 2025.12',
}
```

---

## UI 规范

### 总体布局

```
┌──────────────────────────────────────────────────────────┐
│  信号历史表现       数据范围：2022.01 — 2025.12           │
│──────────────────────────────────────────────────────────│
│  ① 摘要数字（3列）                                       │
│  ② 按分类胜率（左列）  ③ 按评级平均收益（右列）           │
└──────────────────────────────────────────────────────────┘
```

### ① 摘要行

```jsx
<div className="grid grid-cols-3 gap-4 mb-6">
  {[
    { label: '历史信号总数', value: SUMMARY.totalSignals.toLocaleString() },
    { label: 'A 级信号占比', value: SUMMARY.aRatingPct },
    { label: '平均综合评分', value: SUMMARY.avgScore },
  ].map((stat) => (
    <div key={stat.label} className="text-center">
      <p className="text-2xl font-bold text-slate-900">{stat.value}</p>
      <p className="text-xs text-slate-500 mt-0.5">{stat.label}</p>
    </div>
  ))}
</div>
```

### ② 按分类胜率（横向进度条）

```jsx
<div className="space-y-3">
  <h4 className="text-xs font-semibold text-slate-500 uppercase tracking-wide">按事件类型胜率</h4>
  {CATEGORY_STATS.map((stat) => {
    const winRate = Math.round((stat.wins / stat.total) * 100)
    return (
      <div key={stat.category}>
        <div className="flex justify-between items-baseline mb-1">
          <span className="text-xs text-slate-700 truncate max-w-[55%]">{stat.category}</span>
          <div className="flex items-baseline gap-2 shrink-0">
            <span className="text-xs font-semibold text-slate-900">{winRate}%</span>
            <span className={`text-xs font-medium ${stat.avgReturn.startsWith('+') ? 'text-green-600' : 'text-red-500'}`}>
              {stat.avgReturn}
            </span>
          </div>
        </div>
        {/* 进度条 */}
        <div className="h-1.5 bg-slate-100 rounded-full overflow-hidden">
          <div
            className="h-full rounded-full bg-gradient-to-r from-blue-500 to-blue-400"
            style={{ width: `${winRate}%` }}
          />
        </div>
        <p className="text-[10px] text-slate-400 mt-0.5">共 {stat.total} 条信号</p>
      </div>
    )
  })}
</div>
```

> **注意**：`style={{ width: ... }}` 是 inline style，此处因为百分比是运行时计算值，Tailwind JIT 无法静态扫描，必须使用 inline style（项目规范中允许此特例）。

### ③ 按评级平均收益（2×2 格）

```jsx
<div>
  <h4 className="text-xs font-semibold text-slate-500 uppercase tracking-wide mb-3">按评级平均收益</h4>
  <div className="grid grid-cols-2 gap-3">
    {RATING_RETURNS.map((r) => (
      <div key={r.rating} className="bg-slate-50 rounded-xl p-3 text-center">
        <span className="text-xs font-bold text-slate-500 uppercase">{r.rating} 级</span>
        <p className={`text-xl font-bold mt-1 ${r.color}`}>{r.avgReturn}</p>
        <p className="text-[10px] text-slate-400 mt-0.5">{r.count} 条样本</p>
      </div>
    ))}
  </div>
</div>
```

### 完整组件结构

```jsx
export default function SignalPerformancePanel() {
  return (
    <section className="bg-white rounded-xl border border-slate-200 shadow-sm p-5">
      {/* 卡头 */}
      <div className="flex justify-between items-center mb-5">
        <h3 className="text-base font-semibold text-slate-900">信号历史表现</h3>
        <span className="text-xs text-slate-400">数据范围：{SUMMARY.dataRange}</span>
      </div>

      {/* ① 摘要行 */}
      <div className="grid grid-cols-3 gap-4 mb-6">
        {[
          { label: '历史信号总数', value: SUMMARY.totalSignals.toLocaleString() },
          { label: 'A 级信号占比', value: SUMMARY.aRatingPct },
          { label: '平均综合评分', value: SUMMARY.avgScore },
        ].map((stat) => (
          <div key={stat.label} className="text-center">
            <p className="text-2xl font-bold text-slate-900">{stat.value}</p>
            <p className="text-xs text-slate-500 mt-0.5">{stat.label}</p>
          </div>
        ))}
      </div>

      {/* 两列布局：② 胜率 + ③ 评级收益 */}
      <div className="grid grid-cols-1 md:grid-cols-2 gap-6">
        {/* ② 按事件类型胜率 */}
        <div className="space-y-3">
          <h4 className="text-xs font-semibold text-slate-500 uppercase tracking-wide">按事件类型胜率</h4>
          {CATEGORY_STATS.map((stat) => {
            const winRate = Math.round((stat.wins / stat.total) * 100)
            return (
              <div key={stat.category}>
                <div className="flex justify-between items-baseline mb-1">
                  <span className="text-xs text-slate-700 truncate max-w-[55%]">{stat.category}</span>
                  <div className="flex items-baseline gap-2 shrink-0">
                    <span className="text-xs font-semibold text-slate-900">{winRate}%</span>
                    <span className={`text-xs font-medium ${stat.avgReturn.startsWith('+') ? 'text-green-600' : 'text-red-500'}`}>
                      {stat.avgReturn}
                    </span>
                  </div>
                </div>
                <div className="h-1.5 bg-slate-100 rounded-full overflow-hidden">
                  <div
                    className="h-full rounded-full bg-gradient-to-r from-blue-500 to-blue-400"
                    style={{ width: `${winRate}%` }}
                  />
                </div>
                <p className="text-[10px] text-slate-400 mt-0.5">共 {stat.total} 条信号</p>
              </div>
            )
          })}
        </div>

        {/* ③ 按评级平均收益 */}
        <div>
          <h4 className="text-xs font-semibold text-slate-500 uppercase tracking-wide mb-3">按评级平均收益</h4>
          <div className="grid grid-cols-2 gap-3">
            {RATING_RETURNS.map((r) => (
              <div key={r.rating} className="bg-slate-50 rounded-xl p-3 text-center">
                <span className="text-xs font-bold text-slate-500 uppercase">{r.rating} 级</span>
                <p className={`text-xl font-bold mt-1 ${r.color}`}>{r.avgReturn}</p>
                <p className="text-[10px] text-slate-400 mt-0.5">{r.count} 条样本</p>
              </div>
            ))}
          </div>
        </div>
      </div>
    </section>
  )
}
```

---

## DashboardTab.jsx 修改

在现有 `<MarketSummaryGrid>` 之后追加：

```jsx
import SignalPerformancePanel from '../SignalPerformancePanel'

// 在 return 内，MarketSummaryGrid 之后：
<div className="mt-6">
  <SignalPerformancePanel />
</div>
```

---

## 验收标准

- [ ] Dashboard Tab 底部显示「信号历史表现」卡片
- [ ] 3 个摘要数字正确显示
- [ ] 6 条事件类型进度条显示，宽度与胜率对应
- [ ] 正负收益颜色区分（绿/红）
- [ ] 2×2 评级收益格正确显示
- [ ] 移动端单列堆叠（md 以下）
- [ ] `npm run build` 无报错
