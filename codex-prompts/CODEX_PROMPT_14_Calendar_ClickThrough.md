# CODEX PROMPT 14 — 日历条目跳转事件流

## 目标
- 点击日历列表项或月格 chip
- 自动切换到 `events` Tab
- 自动填充 ticker 到搜索框

## 修改文件
- `frontend/src/App.jsx`
- `frontend/src/components/tabs/CalendarTab.jsx`
- `frontend/src/components/CalendarGridView.jsx`
- `frontend/src/components/WorkbenchPanels.jsx`

## 核心实现要求
1. `App.jsx` 新增 `handleCalendarItemSelect(item)`：
   - `handleFiltersChange({ query: item.ticker })`
   - `setActiveTab('events')`
2. `CalendarTab` 接收并透传 `onSelectItem`
3. `CalendarList` / `CalendarGridView` 条目改为可点击按钮
4. `onSelectItem` 采用可选调用：`onSelectItem?.(item)`

## 验收
- [ ] 列表视图点击可跳转并搜索
- [ ] 月格视图点击可跳转并搜索
- [ ] 无破坏性变更（prop 向后兼容）
- [ ] `npm run build` 通过
