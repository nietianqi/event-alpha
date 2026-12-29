# CODEX PROMPT 25 — 提醒规则持久化（Alerts + Watchlist）

## 目标
- 解决“保存只在前端 state 生效”的核心缺口
- 形成规则创建 → 存储 → 读取 → 展示的闭环

## 修改文件
- `backend/src/com/eventalpha/api/EventAlphaServer.java`
- `backend/src/com/eventalpha/data/store/`（新增规则存储类，可参考 `EventSignalDatabase` 风格）
- `frontend/src/services/api.js`
- `frontend/src/components/tabs/AlertsTab.jsx`
- `frontend/src/components/WorkbenchPanels.jsx`（WatchlistPanel）

## 实现要求

1) **后端新增规则接口（最小可用）**
- `GET /api/v1/alerts/rules`
- `POST /api/v1/alerts/rules`
- `GET /api/v1/watchlist/rules`
- `POST /api/v1/watchlist/rules`

2) **存储策略**
- 使用本地 JSON 文件存储（与当前项目一致）：
  - `backend/storage/alert_rules.db.json`
  - `backend/storage/watchlist_rules.db.json`
- 字段包含：
  - `userId`（无登录可用 `guest`）
  - `ruleId`
  - `enabled`
  - `updatedAt`
  - 规则内容字段（市场/类别/阈值/渠道 或 目标价/最低评级/事件推送）

3) **前端接入**
- `api.js` 新增：
  - `getAlertRules` / `saveAlertRules`
  - `getWatchlistRules` / `saveWatchlistRule`
- AlertsTab：
  - 初始化加载规则
  - 新增/启停/删除后调用保存 API
  - 成功显示 toast，失败显示错误文案
- WatchlistPanel：
  - “保存提醒规则”按钮改为真实 API 调用
  - 保存成功后显示 2 秒绿色反馈

4) **向后兼容**
- 若接口失败，UI 不崩溃
- 保留本地 state，给出“保存失败，请重试”提示

## 验收标准
- [ ] Alerts 规则刷新页面后仍保留
- [ ] Watchlist 个股规则刷新页面后仍保留
- [ ] 保存按钮不再仅 `console.log`
- [ ] 成功/失败反馈可见
- [ ] 前后端启动后功能可用，`npm run build` 通过
