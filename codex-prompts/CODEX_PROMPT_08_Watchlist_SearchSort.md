# Codex Prompt #08 — WatchlistTab：搜索与排序工具条

## 任务目标
在 `WatchlistTab.jsx` 增加本地工具条：
1. 关键词搜索（公司名/代码/thesis）
2. 排序切换（暴露分降序 / 代码升序）
3. 命中统计（显示当前命中数量）

> 不改 `WatchlistPanel` 组件 API，优先在 Tab 层处理后再传入。

---

## 修改范围
- 文件：`frontend/src/components/tabs/WatchlistTab.jsx`
- 可选：仅在该文件内新增小工具函数

---

## 实现要求

### 1) 新增状态
```jsx
const [query, setQuery] = useState('')
const [sortMode, setSortMode] = useState('score_desc')
```

### 2) 过滤逻辑
对 `watchlist.items` 进行本地过滤：
- 匹配字段：`ticker`、`companyName`、`thesis`
- 忽略大小写

### 3) 排序逻辑
- `score_desc`：按 `exposureScore` 从高到低
- `ticker_asc`：按 `ticker` 字典序

### 4) 输出数据
保持 `WatchlistPanel` 接口不变，构造：
```jsx
const nextWatchlist = {
  ...watchlist,
  items: processedItems,
}
```
然后：
```jsx
<WatchlistPanel watchlist={nextWatchlist} />
```

### 5) 工具条 UI
- 搜索框
- 排序下拉
- 命中数量文本：`已命中 X / Y`

### 6) 空状态
当 `processedItems.length === 0`，显示空状态卡片（与全局风格一致）。

---

## 验收标准
- [ ] 输入关键词可实时过滤
- [ ] 两种排序可切换
- [ ] 命中数量显示准确
- [ ] 空状态显示正确
- [ ] `npm run build` 无报错
