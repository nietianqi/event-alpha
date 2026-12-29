# Codex Prompt #03 — EventFeed：滚动加载替换分页按钮

## 任务目标
将 `EventFeed.jsx` 的「上一页/下一页」分页按钮改造为**滚动到底部自动加载下一页**，同时保留顶部「显示 X/总 Y」计数。
上一页功能保留为顶部小型链接（用户主动点击回到上一批），不占据主要视觉空间。

## 仓库上下文
- 框架：React 18 + Vite 5，Tailwind CSS v3
- 修改文件：`frontend/src/components/EventFeed.jsx`
- Props 接口：**不得修改**（调用方 `EventsTab.jsx` 传入的所有 props 保持原样）
- **禁止安装任何新 npm 包**（用原生 `IntersectionObserver` 实现）

---

## 现有 Props（保持不变）

```jsx
EventFeed.propTypes = {
  items: Array,           // 当前页事件列表
  selectedEventId: string | null,
  onSelect: function,
  loading: boolean,
  total: number,          // 总条数
  paging: {
    limit: number,
    offset: number,
    returned: number,
    hasNext: boolean,
  },
  onPreviousPage: function,
  onNextPage: function,
}
```

---

## 实现方案

### 核心技术
使用 `IntersectionObserver` 监视列表底部的「哨兵 div」，当哨兵进入视口且 `paging.hasNext === true` 时自动调用 `onNextPage()`。

### 防重复触发
- 使用 `isLoadingMore` ref 防止短时间内重复触发
- `paging.hasNext` 为 false 时停止监听

### 滚动容器
保持现有的 `max-h-[calc(100vh-260px)] overflow-y-auto`，`IntersectionObserver` 的 `root` 设置为该滚动容器（通过 ref）。

---

## 目标 UI 结构

```
┌─────────────────────────────────────┐
│  显示 1-12 / 300   [← 回到上一批]    │  ← 顶部信息栏（简化）
├─────────────────────────────────────┤
│  事件卡片 1                          │
│  事件卡片 2                          │
│  ...                                │
│  事件卡片 12                         │
│                                     │
│  [---- 加载中… ----]                 │  ← 底部哨兵（hasNext时显示spinner）
│  [---- 已加载全部 ---]               │  ← 无更多数据时显示
└─────────────────────────────────────┘
```

---

## 完整实现代码

```jsx
import { useEffect, useRef } from 'react';

const RATING_CLASSES = {
  a: 'bg-green-100 text-green-700',
  b: 'bg-blue-100 text-blue-700',
  c: 'bg-amber-100 text-amber-700',
  d: 'bg-red-100 text-red-700',
};

const DIRECTION_CLASSES = {
  positive: 'bg-green-50 text-green-700',
  negative: 'bg-red-50 text-red-700',
  neutral: 'bg-amber-50 text-amber-700',
};

function formatTime(value) {
  return new Date(value).toLocaleString('zh-CN', {
    month: '2-digit', day: '2-digit',
    hour: '2-digit', minute: '2-digit',
  });
}

function formatWindow(total, offset, returned) {
  if (total === 0) return '0 / 0';
  return `${offset + 1}-${offset + returned} / ${total}`;
}

export default function EventFeed({
  items, selectedEventId, onSelect,
  loading, total, paging,
  onPreviousPage, onNextPage,
}) {
  const scrollRef = useRef(null);    // 滚动容器
  const sentinelRef = useRef(null);  // 底部哨兵
  const isLoadingMore = useRef(false);

  // IntersectionObserver：哨兵进入视口 → 触发加载下一页
  useEffect(() => {
    if (!sentinelRef.current || !scrollRef.current) return;

    const observer = new IntersectionObserver(
      (entries) => {
        const entry = entries[0];
        if (
          entry.isIntersecting &&
          paging.hasNext &&
          !loading &&
          !isLoadingMore.current
        ) {
          isLoadingMore.current = true;
          onNextPage();
          // 300ms 后重置，防止抖动期间重复触发
          setTimeout(() => { isLoadingMore.current = false; }, 300);
        }
      },
      {
        root: scrollRef.current,  // 相对于滚动容器
        rootMargin: '0px 0px 80px 0px',  // 距底部 80px 预加载
        threshold: 0.1,
      }
    );

    observer.observe(sentinelRef.current);
    return () => observer.disconnect();
  }, [paging.hasNext, loading, onNextPage]);

  if (loading && items.length === 0) {
    return (
      <div className="bg-white rounded-xl border border-dashed border-slate-300 p-8 text-center text-slate-400 text-sm">
        正在加载事件流…
      </div>
    );
  }

  if (!items.length) {
    return (
      <div className="bg-white rounded-xl border border-dashed border-slate-300 p-8 text-center text-slate-400 text-sm">
        当前筛选条件下没有匹配事件。
      </div>
    );
  }

  return (
    <div className="flex flex-col gap-2">
      {/* 顶部信息栏 */}
      <div className="flex justify-between items-center text-xs text-slate-500 px-1">
        <span>显示 {formatWindow(total, paging.offset, paging.returned)}</span>
        {paging.offset > 0 && (
          <button
            type="button"
            onClick={onPreviousPage}
            className="text-blue-500 hover:text-blue-700 transition-colors"
          >
            ← 回到上一批
          </button>
        )}
      </div>

      {/* 滚动容器 */}
      <div
        ref={scrollRef}
        className="space-y-3 md:max-h-[calc(100vh-260px)] overflow-y-auto pr-1"
      >
        {items.map((item) => {
          const ratingValue = item.score?.rating ?? item.rating ?? 'C';
          const ratingCls = RATING_CLASSES[ratingValue.toLowerCase()] ?? 'bg-slate-100 text-slate-600';
          const dirCode = item.direction?.code ?? item.direction ?? 'NEUTRAL';
          const dirLabel = item.direction?.label ?? dirCode;
          const dirCls = DIRECTION_CLASSES[dirCode.toLowerCase()] ?? 'bg-slate-100 text-slate-600';
          const isActive = selectedEventId === item.id;

          return (
            <button
              key={item.id}
              type="button"
              onClick={() => onSelect(item.id)}
              className={`w-full text-left rounded-xl border p-4 shadow-sm cursor-pointer transition-all ${
                isActive
                  ? 'feed-card-active'
                  : 'bg-white border-slate-200 hover:-translate-y-0.5 hover:border-blue-300 hover:shadow-md'
              }`}
            >
              <div className="flex justify-between items-start gap-2">
                <div className="flex flex-wrap gap-1.5">
                  <span className="text-xs bg-slate-100 text-slate-600 rounded-full px-2 py-0.5">
                    {item.market?.label ?? item.market}
                  </span>
                  <span className="text-xs bg-slate-100 text-slate-500 rounded-full px-2 py-0.5">
                    {item.category?.label ?? item.category}
                  </span>
                  <span className={`text-xs rounded-full px-2 py-0.5 ${dirCls}`}>{dirLabel}</span>
                </div>
                <span className={`text-xs font-bold rounded-full px-2 py-0.5 shrink-0 ${ratingCls}`}>
                  {ratingValue}
                </span>
              </div>
              <h3 className="text-sm font-semibold text-slate-900 mt-2">{item.companyName}</h3>
              <p className="text-sm font-medium text-slate-700 mt-0.5">{item.eventType}</p>
              <p className="text-xs text-slate-500 mt-1 line-clamp-2 leading-relaxed">{item.summary}</p>
              <div className="flex flex-wrap gap-3 text-xs text-slate-400 mt-2">
                <span>{item.ticker}</span>
                <span>{formatTime(item.publishedAt)}</span>
                <span className="font-medium text-slate-600">Score {item.score?.total ?? '--'}</span>
              </div>
            </button>
          );
        })}

        {/* 底部哨兵 / 状态指示 */}
        <div ref={sentinelRef} className="py-3 text-center">
          {loading ? (
            <span className="text-xs text-slate-400 animate-pulse">正在加载更多…</span>
          ) : paging.hasNext ? (
            <span className="text-xs text-slate-300">↓ 继续滚动加载</span>
          ) : (
            <span className="text-xs text-slate-300">— 已显示全部 {total} 条 —</span>
          )}
        </div>
      </div>
    </div>
  );
}
```

---

## 注意事项

1. **`onNextPage` 依赖**：`IntersectionObserver` 在 `useEffect` 依赖数组中包含 `onNextPage`，Codex 实现时请确保 `App.jsx` 中 `goToNextPage` 使用 `useCallback` 包裹，否则每次渲染都会重新创建 observer。
   → 若不想修改 App.jsx，在 useEffect 内部用 `ref` 存储 `onNextPage` 最新值来规避：
   ```jsx
   const onNextPageRef = useRef(onNextPage);
   useEffect(() => { onNextPageRef.current = onNextPage; }, [onNextPage]);
   ```

2. **分页 vs 追加**：当前 API 每次返回「当前页」的数据（覆盖，非追加）。
   滚动加载的本质是：滚动到底 → 调用 `onNextPage` → `App.jsx` 更新 offset → API 返回新一页数据 → `items` 被新数据**替换**（不是追加）。
   这与真正的「无限滚动」（追加模式）不同，是有意为之。用户可通过「回到上一批」返回。

3. 如果后续要改为真正追加模式，需要在 `App.jsx` 层积累 items，但这不在本 Prompt 范围内。

---

## 验收标准

- [ ] 滚动到列表底部自动触发 `onNextPage()`
- [ ] 300ms 内不重复触发
- [ ] `paging.hasNext === false` 时显示「已显示全部 N 条」
- [ ] 加载中时显示 animate-pulse 文字
- [ ] 顶部「回到上一批」仅在 `offset > 0` 时显示
- [ ] `npm run build` 无报错
