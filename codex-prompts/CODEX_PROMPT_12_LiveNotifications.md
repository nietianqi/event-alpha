# CODEX PROMPT 12 — 通知中心接入真实数据

## 目标
- 移除通知中心硬编码 Mock
- 轮询真实高分事件生成通知
- 支持单条已读、全部已读
- 已读状态持久化到 `localStorage`

## 修改文件
- `frontend/src/App.jsx`
- `frontend/src/components/NotificationDropdown.jsx`

## 核心实现要求
1. `useLiveNotifications()`：
   - 每 120 秒请求 `GET /api/v1/public/events?limit=10&sortBy=score&sortDir=desc`
   - 过滤 `score.total >= 72`
   - 生成通知对象（标题、评分、相对时间、tabTarget）
2. 已读持久化：
   - Key：`ea_seen_notifs`
   - 刷新页面后保留已读状态
3. 组件改造：
   - `NotificationDropdown` 改为纯 props 驱动
   - 删除内部 `MOCK_NOTIFICATIONS`

## 验收
- [ ] 通知内容来自真实事件
- [ ] 无 `MOCK_NOTIFICATIONS` 常量
- [ ] 已读状态刷新后保留
- [ ] `markRead/markAllRead` 生效
- [ ] `npm run build` 通过
