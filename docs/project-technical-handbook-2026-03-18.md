# Event Alpha 技术手册（2026-03-18）

## 1. 技术目标

技术体系围绕三件事构建：
- 多源公告采集与统一事件模型
- 分层 API（Free / Pro / Member）稳定交付
- 前端事件工作流（筛选、评分、提醒、规则）高可用

---

## 2. 技术栈与目录

## 2.1 技术栈
- 后端：Java 17 + JDK 原生 `HttpServer`（零第三方框架）
- 前端：React + Vite + Tailwind
- 存储：本地 JSON（事件、规则、用户态）
- 通信：REST JSON API

## 2.2 关键目录
- `backend/src/com/eventalpha/api`：路由与接口层
- `backend/src/com/eventalpha/data`：业务服务与聚合逻辑
- `backend/src/com/eventalpha/data/source`：外部采集器与调度
- `backend/src/com/eventalpha/data/store`：本地持久化实现
- `backend/src/com/eventalpha/model`：领域模型与评分模型
- `frontend/src/components`：组件层
- `frontend/src/components/tabs`：页面级 Tab 组件
- `frontend/src/services/api.js`：前端 API SDK
- `frontend/src/hooks`：轮询等业务 hooks

---

## 3. 后端架构

## 3.1 分层
1. API 层：`EventAlphaServer`
   - 路由注册、参数解析、鉴权、错误映射、CORS
2. 业务层：`PlatformService`
   - 数据聚合、筛选、排序、分页、分层投影、Dashboard 组装
3. 采集层：`IngestionService` + 各 `Collector`
   - 官方源抓取、结构标准化、调度执行
4. 存储层：`EventSignalDatabase` / `UserRuleDatabase`
   - 本地 JSON 持久化（事件、提醒规则、自选规则）

## 3.2 采集链路
采集器（当前）：
- `SecEdgarAtomCollector`
- `JpxTdnetCollector`
- `HkexNewsJsonCollector`
- `CninfoAnnouncementCollector`

流程：
1. 服务启动加载本地事件库
2. `IngestionService` 启动并按周期刷新
3. 采集器产出统一 `EventSignal`
4. 去重合并后写入 `event_signals.db.json`
5. `PlatformService` 使用「采集数据 + seed 数据」对外服务

## 3.3 评分与排序
- `ScoreBreakdown` 包含总分与机会分：`score.total` / `score.opportunity`
- 排序支持：`sortBy=score|opportunity|time`
- 前端默认可按机会分排序，用于“可执行性优先”

---

## 4. API 体系（当前版本）

## 4.1 核心页面 API
- `GET /api/dashboard`
- `GET /api/events`
- `GET /api/events/{id}`
- `GET /api/calendar`
- `GET /api/watchlist`
- `GET /api/brief`
- `GET /api/alerts`
- `GET /api/templates`

## 4.2 分层事件 API
- `GET /api/v1/public/events`
- `GET /api/v1/pro/events`
- `POST /api/v1/auth/validate-key`
- `GET /api/v1/member/events`

差异：
- Public：字段简化、延迟、过滤人工复核事件
- Pro/Member：完整字段、近实时、更高查询上限

## 4.3 规则与提醒 API
- `GET /api/v1/alerts/rules`
- `POST /api/v1/alerts/rules`
- `GET /api/v1/watchlist/rules`
- `POST /api/v1/watchlist/rules`
- `GET /api/v1/triggers/history`
- `POST /api/v1/triggers/refresh`

规则关键字段（当前）：
- Alerts：`market` / `category` / `opportunityThreshold` / `channel` / `enabled`
- Watchlist：`itemId` / `priceTarget` / `minRating` / `opportunityThreshold` / `followGlobalThreshold` / `notifyEvent` / `enabled`

## 4.4 鉴权 API
- `POST /api/auth/send-code`
- `POST /api/auth/register`
- `POST /api/auth/login`
- `GET /api/auth/me`
- `POST /api/auth/me`
- `POST /api/auth/plan`
- `POST /api/auth/logout`

---

## 5. 前端架构与状态流

## 5.1 App 主状态
`frontend/src/App.jsx` 统一承载：
- 导航与 Tab 状态：`activeTab`
- 事件流：`eventsPayload` / `filters` / `selectedEventId`
- 认证：`authToken` / `authUser`
- 提醒：`notifications`
- 自选：远端 `watchlist` + 本地 `localWatchlistItems`
- 国际化选择：`language`（本地持久化）

## 5.2 关键衍生计算（useMemo）
- `requestFilters`：服务端请求参数（明确排除纯前端日期过滤）
- `signalStats`：SignalPerformancePanel 实时统计
- `radarBoards`：Dashboard 四大榜单
- `mergedWatchlist`：本地与远端自选融合

## 5.3 规则联动流（已实现）
1. Alerts 写入全局机会分阈值
2. Watchlist 加载时读取全局阈值并计算 `globalOpportunityThreshold`
3. 个股规则可选择：
   - 跟随全局阈值（`followGlobalThreshold=true`）
   - 使用自定义阈值
4. 列表行实时预览触发状态：
   - 可触发 / 未达阈值 / 推送关闭 / 分数未知

---

## 6. 数据模型与持久化

## 6.1 事件库
- 文件：`backend/storage/event_signals.db.json`
- 数据来源：采集器 + seed 合并结果
- 用途：事件流查询、评分统计、榜单与提醒

## 6.2 规则库
- `backend/storage/alert_rules.db.json`
- `backend/storage/watchlist_rules.db.json`
- `backend/storage/notifications.db.json`
- `backend/storage/trigger_logs.db.json`
- 统一由 `UserRuleDatabase` 管理：
  - 按 `userId` 隔离
  - upsert / replace / delete
  - 自动更新时间戳

## 6.3 前端本地持久化
- `event_alpha_auth_token`
- `ea_seen_notifs`
- `event_alpha_watchlist`
- `event_alpha_language`

---

## 7. 非功能设计

## 7.1 可用性
- 接口错误统一处理：400/401/404/405/500
- Pro 鉴权失败自动回退 Free 数据，避免页面不可用
- 前端关键交互均有反馈：loading / toast / empty state

## 7.2 性能
- 事件请求按 `query` 做防抖
- 事件页自动刷新可开关
- 仅在必要字段变化时重置分页偏移
- Dashboard 统计与榜单采用 `useMemo`

## 7.3 可演进性
- API 已预留分层路径：public/pro/member
- 规则系统可持续扩展字段（例如渠道策略、静默时段）
- 评分模型支持继续扩展（机会分、风险分、执行成本）

---

## 8. 运行与验证

## 8.1 后端
```powershell
$sourceFiles = Get-ChildItem -Path backend\src -Filter *.java -Recurse | Select-Object -ExpandProperty FullName
New-Item -ItemType Directory -Force -Path backend\out | Out-Null
javac -encoding UTF-8 -d backend\out $sourceFiles
java -cp backend\out com.eventalpha.Application
```

## 8.2 前端
```powershell
cd frontend
npm run dev
npm run build
```

## 8.3 冒烟检查（建议）
- 切换日期预设：不触发多余事件 API 请求
- Watchlist 规则保存后刷新：数据保留
- Alerts 阈值变更后：Watchlist 联动阈值变化
- 语言切换后刷新：保持上次选择

---

## 9. 下一步技术改进（建议优先级）

## P0
1. ✅ 通知已读状态后端持久化（替代纯本地）
2. ✅ Pro Key 实时校验接口（`/api/v1/auth/validate-key`）
3. ✅ 规则触发日志持久化 + 历史查询（`/api/v1/triggers/history`）

## P1
1. PostgreSQL 迁移（事件/规则/触发记录）
2. API 限流、配额与调用审计
3. 导出任务异步化（大数据量 CSV）

## P2
1. Redis 与缓存层优化（热点榜单/过滤结果）
2. 事件流订阅（SSE/WebSocket）
3. Desk/API 服务级 SLA 与交付规范

---

## 10. 文档真相源

- 当前真实实现请以 `docs/CURRENT_STATE.md` 为准
- 规划性内容需明确标注“规划中”，避免与当前状态混写
