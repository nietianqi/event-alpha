# Codex Prompt #07 — CalendarTab：本地筛选与分组展示

## 任务目标
在 `CalendarTab.jsx` 增加「本地筛选 + 日期分组」能力：
1. 市场筛选（全部/US/JP/CN/HK）
2. 重要度筛选（全部/高/中）
3. 状态筛选（全部）
4. 按 `date` 分组渲染

> 不改后端接口，不引入新依赖。

---

## 修改范围
- 文件：`frontend/src/components/tabs/CalendarTab.jsx`
- 不修改：`frontend/src/services/api.js`

---

## 实现要求

### 1) 新增状态
```jsx
const [marketFilter, setMarketFilter] = useState('ALL')
const [importanceFilter, setImportanceFilter] = useState('ALL')
const [statusKeyword, setStatusKeyword] = useState('')
```

### 2) 过滤逻辑
基于 `calendar.items` 过滤：
- 市场：`item.market.code`
- 重要度：`item.importance`
- 状态关键词：`item.status` 包含匹配（忽略大小写）

### 3) 分组逻辑
按日期分组：
```jsx
const grouped = filteredItems.reduce((acc, item) => { ... }, {})
const sortedDates = Object.keys(grouped).sort()
```

### 4) 渲染结构
- 顶部筛选条（3 个控件）
- 下方按日期分组渲染卡片列表
- 每组标题显示日期 + 数量

卡片字段：
- `title`
- `market.label` + `ticker` + `kind`
- `importance`、`status`

### 5) 空状态
```jsx
<div className="bg-white rounded-xl border border-dashed border-slate-300 p-8 text-center text-slate-400 text-sm">
  当前筛选条件下暂无日历事件。
</div>
```

---

## 验收标准
- [ ] 3 个筛选条件可组合生效
- [ ] 列表按日期分组
- [ ] 每组显示该日事件数量
- [ ] 空状态显示正常
- [ ] `npm run build` 无报错
