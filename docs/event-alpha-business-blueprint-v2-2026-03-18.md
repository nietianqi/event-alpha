# Event Alpha 业务升级蓝图（2026-03-18）

> 2026-12-28：业务功能、定价和盈利模式以 [business-model-and-feature-spec.md](business-model-and-feature-spec.md) 为准，本文保留作背景资料。

## 1. 产品定位（从“资讯站”升级为“决策站”）

**定位一句话**  
中国 / 美国 / 香港 / 日本四地官方事件驱动情报站：把官方公告转成可计算、可排序、可预警、可复盘的交易信号。

**核心闭环**  
官方公告抓取 → 事件识别与标准化 → 机会分/风险分计算 → 套利计算器 → 个性化预警 → 历史复盘与 API 输出

---

## 2. 目标用户与价值

### 用户分层
- **Free**：需要“快速看懂今天发生了什么”
- **Pro**：需要“知道能不能做、值不值得做”
- **Desk/API**：需要“把事件信号接入自己的研究/交易系统”

### 每层价值
- **Free**：事件流 + 日历 + 基础筛选 + 延迟榜单
- **Pro**：实时提醒 + 套利计算器 + 跨市场 watchlist + 高级筛选
- **Desk/API**：低延迟接口 + 事件明细字段 + 审计与调用统计

---

## 3. 信息架构（在现有 7 Tab 上增强，不推倒重来）

### Dashboard（升级为“事件雷达首页”）
- 今日硬催化套利榜（现金并购/私有化/TOB）
- 今日回购与资本回报榜
- 今日预期差事件榜（分拆/IPO/股东行为/重组）
- 今日风险回避榜（减持/失败交易/监管处罚）
- 数据源状态（官方源覆盖、时延、最新采集时间）

### Events（升级为“事件决策台”）
- 多维筛选 + 时间预设 + 自动刷新
- 事件详情（原文链接、关键条款、相似案例）
- **新增**：机会分、风险分、套利计算器（现金并购/换股并购）

### Calendar（升级为“可行动日历”）
- 列表 + 月格 + 市场/类型/国家筛选
- 点击条目直接跳转 Events 并预填 ticker

### Watchlist（升级为“组合观察与个股规则”）
- 个股规则（目标价/评级阈值/事件推送）持久化
- 事件详情“加入自选”与 Watchlist 实时同步

### Alerts（升级为“全局规则中心”）
- 全局规则（市场/类别/阈值/渠道）持久化
- 渠道连接状态（Email 已连接、其他未连接待授权）

### Strategy（升级为“策略模板执行入口”）
- 模板说明 + 一键“用此策略扫描事件”
- 直接跳转 Events 并自动填入市场/分类筛选

### Profile
- 账号、安全、会员状态
- 仅保留“查看套餐详情”入口，升级动作集中在 Strategy

---

## 4. 数据源策略（权威 + 快速）

## 四地官方源优先级
- **CN**：CSRC / CNINFO / SSE / SZSE / NEEQ
- **US**：SEC EDGAR / SEC Rulemaking & Press / Nasdaq Rule Filings / NYSE Corporate Actions / FTC HSR
- **HK**：HKEXnews / HKEX Listing Rules & Guidance / SFC Takeovers & Mergers
- **JP**：TDnet / JPX Company Announcements / EDINET / FSA Weekly

## 采集策略（SLO）
- **T1 官方结构化源**：目标延迟 ≤ 1~5 分钟
- **T2 官方网页源**：目标延迟 ≤ 5~15 分钟
- **T3 辅助聚合源**：目标延迟 ≤ 15~30 分钟（仅用于发现，不作最终裁决）

## 数据治理规则
- 官方源优先入库，辅助源仅作为补充/对照
- 同事件跨源去重（ticker + 事件类型 + 时间桶 + 关键条款哈希）
- 每条事件保留 `sourceName`、`sourceUrl`、`publishedAt`、`collectedAt`

---

## 5. 事件模型与评分模型（可盈利逻辑）

## 六大事件簇
1. 现金并购 / 私有化  
2. 换股并购 / 吸收合并  
3. 回购 / TOB / 自社株買い  
4. 分红 / 特别分红 / 资本回报  
5. 分拆 / IPO / 上市地变化 / 指数调整  
6. 可转债 / 配股 / 定增 / 减持 / 重大资产重组

## 评分框架（V2）
`事件机会分 = 收益潜力 × 成功概率 × 时效系数 × 流动性系数 − 风险惩罚 − 对冲成本`

落地子项：
- **Impact**：理论价格影响
- **Certainty**：条款确定性（现金要约 > 董事会提议 > 传闻）
- **Speed**：兑现周期与年化效率
- **Liquidity**：成交/借券/滑点可执行性
- **Penalty**：监管审批、融资失败、条款复杂度、跨境风险

---

## 6. 套利计算器（前端必备）

### 现金并购
- 毛利差 = 要约价 - 现价
- 毛利率 = 毛利差 / 现价
- 年化利差 ≈ 毛利率 × 365 / 剩余天数

### 换股并购
- 隐含价值 = 换股比例 × 收购方现价
- 价差 = 隐含价值 - 目标方现价
- 对冲参考 = 多目标 / 空收购方（展示借券成本与风险提示）

---

## 7. 数据库设计（建议从现有 JSON 存储平滑升级）

## 核心表
- `sources`：数据源主表（市场、类型、权威级别、目标延迟）
- `ingestion_runs`：采集任务运行记录（开始/结束/状态/数量/错误）
- `raw_documents`：原始公告快照（正文、链接、发布时间、hash）
- `normalized_events`：标准化事件（ticker、类型、方向、置信度、评分）
- `event_terms`：关键条款（要约价、换股比例、截止日、审批节点）
- `event_scores`：评分明细（Impact/Certainty/Speed/Liquidity/Penalty）
- `watchlist_items`：用户自选
- `watchlist_rules`：用户个股规则
- `alert_rules`：用户全局规则
- `notifications`：通知投递与已读状态
- `api_usage_logs`：会员/API 调用日志（限流与审计）

## 最小索引建议
- `normalized_events(market, published_at desc)`
- `normalized_events(ticker, published_at desc)`
- `normalized_events(category, score_total desc)`
- `alert_rules(user_id, enabled)`
- `notifications(user_id, read, created_at desc)`

---

## 8. 会员 API 设计（面向变现）

## Free
- `GET /api/v1/public/events`
- `GET /api/v1/public/calendar`

## Pro
- `GET /api/v1/pro/events`（更低延迟 + 更全字段）
- `GET /api/v1/pro/arbitrage/:eventId`（计算器参数）
- `POST /api/v1/pro/alerts/rules`

## Desk/API
- `GET /api/v1/member/events/stream`（轮询或 SSE）
- `GET /api/v1/member/events/:id/full`
- `GET /api/v1/member/scores/history`
- `GET /api/v1/member/export/events.csv`

---

## 9. 盈利模式（3 层）

- **Free（获客）**：事件列表、延迟榜单、部分原文
- **Pro（主收入）**：实时提醒、套利计算器、策略扫描、跨市场 watchlist、高级筛选
- **Desk/API（高客单）**：数据接口、信号输出、团队权限、审计日志、SLA

---

## 10. 12 周实施路线图（建议）

### Phase 1（第 1~4 周）：基础收益化能力
- Watchlist/Alerts 规则持久化
- 事件详情接入套利计算器
- Dashboard 四大榜单（雷达首页）

### Phase 2（第 5~8 周）：数据与评分升级
- 评分 V2（机会分 + 风险分）
- 官方源优先级与时延监控
- 事件条款抽取（要约价/换股比例/截止日）

### Phase 3（第 9~12 周）：会员与 API 商业化
- Pro 与 Desk 分层 API
- 已读通知持久化与投递状态闭环
- 导出、调用统计、限流与账单基线

---

## 11. 当前代码基线对应关系（便于开发排期）

- 已有：`/api/v1/sources/catalog`、`/api/v1/ingestion/status`、`/api/v1/*events`
- 已有：Dashboard / Events / Calendar / Watchlist / Alerts / Strategy / Profile 七大 Tab
- 已有：轮询、通知、CSV、SourceStatusPanel、SignalPerformancePanel 数据驱动
- 待强化：规则持久化、套利计算器、榜单化首页、评分 V2、会员 API 分层字段
