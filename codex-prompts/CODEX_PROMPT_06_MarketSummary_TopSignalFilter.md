# Codex Prompt #06 — MarketSummary：高分样本筛选与更多展开

## 任务目标
在 `MarketSummaryGrid.jsx` 的「高分样本」区域新增：
1. 评级筛选（`全部 / A / B及以上`）
2. `显示更多 / 收起` 控制（默认显示 4 条）
3. 空状态提示（筛选后无结果）

> 不引入新依赖，不改 API 层。

---

## 修改范围
- 文件：`frontend/src/components/MarketSummaryGrid.jsx`
- 不修改：`frontend/src/services/api.js`

---

## 实现要求

### 1) 组件内部状态
在 `MarketSummaryGrid` 内新增：
```jsx
const [ratingFilter, setRatingFilter] = useState('ALL')
const [expanded, setExpanded] = useState(false)
```

### 2) 过滤逻辑
以 `signal.score.rating` 为准：
- `ALL`：不过滤
- `A`：仅 `A`
- `AB`：`A` 或 `B`

```jsx
const filteredSignals = topSignals.filter(...)
const visibleSignals = expanded ? filteredSignals : filteredSignals.slice(0, 4)
```

### 3) UI 结构
在「高分样本」标题行右侧加入筛选按钮组：
- `全部`
- `A`
- `B及以上`

按钮样式：
- 激活：`bg-blue-600 text-white`
- 未激活：`bg-slate-100 text-slate-600 hover:bg-slate-200`

### 4) 展开/收起
当 `filteredSignals.length > 4` 时显示按钮：
- 未展开：`显示更多`
- 已展开：`收起`

### 5) 空状态
当 `filteredSignals.length === 0`：
```jsx
<p className="text-xs text-slate-400 text-center py-6">当前筛选条件下暂无样本</p>
```

---

## 验收标准
- [ ] 可切换 3 种评级筛选
- [ ] 默认仅显示前 4 条
- [ ] 点击「显示更多」可展开全部
- [ ] 筛选后无数据时有空状态提示
- [ ] `npm run build` 无报错
