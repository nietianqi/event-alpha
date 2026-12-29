# CODEX PROMPT 27 — 通知持久化与提醒中心

## 目标
- 解决“通知已读状态只在本地有效、刷新后语义不稳定”的问题
- 建立通知读写闭环：生成 → 存储 → 已读 → 历史查询

## 修改文件
- `backend/src/com/eventalpha/api/EventAlphaServer.java`
- `backend/src/com/eventalpha/data/store/`（新增通知存储类，参考 `UserRuleDatabase`）
- `frontend/src/services/api.js`
- `frontend/src/App.jsx`（`useLiveNotifications`）
- `frontend/src/components/NotificationDropdown.jsx`

## 实现要求

1) **后端新增通知接口（最小可用）**
- `GET /api/v1/notifications`
- `POST /api/v1/notifications/read`
- `POST /api/v1/notifications/read-all`

请求参数：
- `userId`（未登录可用 `guest`）
- `id`（单条已读）

返回字段建议：
- `items`：通知列表（含 `id/title/body/time/read/tabTarget`）
- `unreadCount`
- `updatedAt`

2) **通知存储策略**
- 本地 JSON 文件：
  - `backend/storage/notifications.db.json`
- 字段至少包含：
  - `userId`
  - `id`
  - `read`
  - `createdAt`
  - `updatedAt`
  - `payload`（标题、正文、跳转目标等）

3) **前端接入**
- `api.js` 新增：
  - `getNotifications`
  - `markNotificationRead`
  - `markNotificationsReadAll`
- `App.jsx` 的 `useLiveNotifications`：
  - 首次进入先拉取后端通知并合并实时抓取结果
  - `markRead` / `markAllRead` 改为真实 API 调用
  - 保留本地兜底（接口失败时不崩）

4) **NotificationDropdown 交互**
- 顶部显示未读数量
- “全部已读”点击后未读数立即归零
- 单条点击后立刻变已读并跳转对应 tab

5) **向后兼容**
- 保留 `ea_seen_notifs` 作为 fallback，不阻断现有体验
- API 异常时显示轻提示，不影响下拉面板可用

## 验收标准
- [ ] 刷新页面后，已读状态保持不丢失
- [ ] 点击“全部已读”后角标清零，刷新后仍保持
- [ ] 单条通知点击后 read=true 且可跳转 tab
- [ ] 未登录用户使用 `guest` 也可持久化已读
- [ ] `npm run build` 通过，后端编译通过
