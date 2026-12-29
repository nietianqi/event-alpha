# CODEX PROMPT 29 — 规则触发引擎与可解释日志中心

## 目标
- 从“保存规则”升级到“看到规则何时触发、为何触发”
- 为付费核心价值（提醒可靠性）提供可解释证据

## 修改文件
- `backend/src/com/eventalpha/api/EventAlphaServer.java`
- `backend/src/com/eventalpha/data/PlatformService.java`
- `backend/src/com/eventalpha/data/store/`（新增触发记录存储类）
- `frontend/src/services/api.js`
- `frontend/src/components/tabs/AlertsTab.jsx`
- `frontend/src/components/WorkbenchPanels.jsx`（WatchlistPanel 可选补充）

## 实现要求

1) **新增触发记录接口**
- `GET /api/v1/alerts/hits`
- `POST /api/v1/alerts/hits/recompute`（手动重算，可选）

查询参数：
- `userId`
- `scope`（`global` / `watchlist` / `all`）
- `limit`

返回字段建议：
- `hitId`
- `ruleId` / `itemId`
- `eventId`
- `ticker`
- `triggeredAt`
- `scope`
- `reason`（例如：`opportunity 81 >= threshold 75`）
- `snapshot`（触发时关键字段快照）

2) **触发判定逻辑（最小版）**
- 全局规则命中条件：
  - 市场匹配（或 ALL）
  - 分类匹配（或空）
  - `event.score.opportunity >= opportunityThreshold`
- Watchlist 规则命中条件：
  - ticker 对应 item
  - `notifyEvent = true`
  - `event.score.opportunity >= effectiveThreshold`

3) **去重与幂等**
- 同一用户 + 同一规则 + 同一事件，只记录一次 hit
- 重算时不重复写入

4) **前端提醒中心展示**
- AlertsTab 新增“最近触发”列表卡片
- 每条展示：
  - ticker / 事件类型
  - 命中规则
  - 命中原因
  - 触发时间
- 空态文案：暂无触发记录

5) **Watchlist 补充（可选）**
- 在个股规则展开区显示最近一次触发时间与原因

## 验收标准
- [ ] 命中规则后可在 AlertsTab 看到触发记录
- [ ] 触发记录包含可解释 reason
- [ ] 同一事件重复刷新不会生成重复记录
- [ ] 无规则或无命中时 UI 不报错且有空态
- [ ] `npm run build` 与后端编译通过
