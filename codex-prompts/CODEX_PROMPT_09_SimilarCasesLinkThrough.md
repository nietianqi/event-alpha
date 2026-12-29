# Codex Prompt #09 — EventDetailCard 历史相似案例跳转

## 任务目标
在 `EventDetailCard` 的**「历史」Tab** 中，将「历史相似案例」列表中的每条记录升级为**可点击**：
- 点击相似案例 → 调用 `onSelectSimilar(eventId)` 回调 → 父组件切换当前展示的事件详情
- 视觉：hover 效果 + 可点击的右箭头图标

---

## 仓库上下文

- **修改文件**：`frontend/src/components/EventDetailCard.jsx`
- **修改文件**：`frontend/src/components/tabs/EventsTab.jsx`（接收并传递 `onSelectSimilar`）
- Tailwind CSS v3，无新增依赖

---

## EventDetailCard Props 变更

新增 prop：

```ts
onSelectSimilar?: (eventId: string) => void
```

完整 Props 签名（保留原有 `loading` prop，新增 `onSelectSimilar`）：
```ts
interface EventDetailCardProps {
  event: object | null
  loading: boolean              // 原有，保留不动
  onSelectSimilar?: (eventId: string) => void  // ← 新增
}
```

---

## 相似案例数据结构（现有，来自 `event.similarCases`）

```ts
interface SimilarCase {
  id: string           // 目标事件 id（用于跳转）
  companyName: string
  eventType: string
  outcome: string      // 如 '+12.3%（5天）'
  similarity: number   // 0-100，相似度分
}
```

若 `id` 为空字符串或不存在，则该条不可跳转（降级为只读行）。

---

## renderHistory 函数改造

在 `EventDetailCard.jsx` 中，找到 `renderHistory()` 内的相似案例列表，将每条记录从 `<div>` 改为：

```jsx
{(event.similarCases ?? []).map((c) => {
  const isClickable = Boolean(c.id) && Boolean(onSelectSimilar)
  const Tag = isClickable ? 'button' : 'div'

  return (
    <Tag
      key={c.id ?? c.companyName}
      type={isClickable ? 'button' : undefined}
      onClick={isClickable ? () => onSelectSimilar(c.id) : undefined}
      className={`flex justify-between items-start py-2.5 border-b border-slate-100 last:border-0 ${
        isClickable
          ? 'hover:bg-blue-50 cursor-pointer -mx-2 px-2 rounded-lg transition-colors group'
          : ''
      }`}
    >
      <div className="flex-1 min-w-0">
        <p className="text-sm font-medium text-slate-800">
          {c.companyName}
          {isClickable && (
            <span className="ml-1 text-slate-300 group-hover:text-blue-400 transition-colors">→</span>
          )}
        </p>
        <p className="text-xs text-slate-500 mt-0.5">{c.eventType}</p>
      </div>
      <div className="text-right shrink-0 ml-3">
        <span className={`text-sm font-semibold ${
          c.outcome?.startsWith('+') ? 'text-green-600' : c.outcome?.startsWith('-') ? 'text-red-500' : 'text-slate-600'
        }`}>
          {c.outcome}
        </span>
        <p className="text-xs text-slate-400 mt-0.5">相似度 {c.similarity}%</p>
      </div>
    </Tag>
  )
})}
```

---

## EventsTab.jsx 修改

`EventsTab` 当前调用方式（App.jsx 传入 `currentEvent` 和 `onSelectEvent`）：

```jsx
// 现有（不要改这一行以外的其他内容）
<EventDetailCard event={currentEvent} loading={detailLoading} />

// 改为：
<EventDetailCard
  event={currentEvent}
  loading={detailLoading}
  onSelectSimilar={onSelectEvent}
/>
```

> `onSelectEvent` 已在 EventsTab 的 props 中存在（来自 App.jsx 的 `setSelectedEventId`），直接传入即可，无需新增任何 props。

---

## 边界情况说明

**相似案例 ID 不在当前页**：点击相似案例会调用 `onSelectEvent(id)`，App.jsx 的 `currentEvent` 通过 `eventsPayload.items.find(...)` 查找。若该事件在不同页面，`currentEvent` 会变为 `null`，`EventDetailCard` 将显示「请先在左侧选择一个事件」。

这是预期行为（当前阶段可接受），不需要额外处理。**不要**为此新增 API 调用逻辑。

---

## 数据兜底

`event.similarCases` 可能为 `undefined`/`null`/`[]`，使用 `?? []` 兜底，已有代码中应已存在，无需额外处理。

---

## 验收标准

- [ ] 历史 Tab 的相似案例行在 `c.id` 存在时可点击（tag=button）
- [ ] hover 时行背景变蓝 + 公司名后出现 → 箭头
- [ ] 点击后调用 `onSelectSimilar(c.id)` → EventDetailCard 切换为目标事件
- [ ] `c.id` 为空时显示为只读行（无 hover 效果，无箭头）
- [ ] 正/负收益颜色：绿色/红色
- [ ] 移动端 375px 正常
- [ ] `npm run build` 无报错
