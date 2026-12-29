# CODEX PROMPT 11 — 新事件轮询 + Tab 角标

## 目标
- 每 60 秒轮询采集状态与最新事件
- 在 `events` Tab 显示 `+N` 新事件角标（移动端/桌面端一致）
- 顶部导航显示“最后更新 X 分钟前”
- 切到 `events` Tab 后清零角标

## 修改文件
- `frontend/src/hooks/useNewEventPoller.js`（新增）
- `frontend/src/App.jsx`
- `frontend/src/components/TopNav.jsx`
- `frontend/src/components/BottomTabBar.jsx`
- `frontend/src/services/api.js`

## 核心实现要求
1. `useNewEventPoller(intervalMs=60000)` 返回：
   - `newCount`
   - `lastUpdatedAt`
   - `clearNewCount()`
2. 轮询：
   - `GET /api/v1/ingestion/status`
   - `GET /api/v1/public/events?limit=5&sortBy=time&sortDir=desc`
3. `App.jsx`：
   - 维护 `tabBadges = { events: newCount }`
   - `activeTab==='events'` 时调用 `clearNewCount()`
4. 角标显示规则：
   - `<=0` 不显示
   - `>9` 显示 `9+`

## 验收
- [ ] 60 秒自动轮询
- [ ] `events` 角标显示正确
- [ ] 进入 `events` 后角标清零
- [ ] TopNav 显示“最后更新 X 分钟前”
- [ ] `npm run build` 通过
