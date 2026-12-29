# 数据来源、实时性、数据库与会员接口（2026-03-18）

## 1) 权威 + 快速的数据来源（优先级）

## 目标原则
- **权威**：优先官方监管披露与交易所源头。
- **速度**：缩短抓取间隔，优先结构化可拉取接口。
- **统一**：跨市场统一字段与事件标签。

## Source Catalog（已在接口开放）
1. **US — SEC EDGAR**
   - 类型：官方监管披露
   - 覆盖：`8-K / 10-Q / 10-K / 13D/13G / Form 4 / 13F`
   - 接口：`data.sec.gov` 与 EDGAR 搜索体系
2. **JP — JPX TDnet**
   - 类型：交易所适时开示
   - 覆盖：回购、业绩修正、TOB/MBO、治理动作
3. **HK — HKEXnews**
   - 类型：交易所公告源
   - 覆盖：私有化、配售、盈利警告、复牌
4. **CN — 巨潮资讯（CNINFO）**
   - 类型：法定披露网站
   - 覆盖：可转债、重组、业绩预告、股东变动

---

## 2) 实时性策略（已实现）

- 采集服务启动即执行首次拉取。
- 定时刷新默认 **60 秒**（环境变量可调）：
  - `EVENT_ALPHA_INGEST_INTERVAL_SEC`
  - 范围：15~3600 秒
- 支持手动触发立即刷新：
  - `POST /api/v1/ingestion/refresh`
- 运行状态可观测：
  - `GET /api/v1/ingestion/status`

---

## 3) 数据库存储（已实现）

采用轻量本地数据库文件（零外部依赖）：
- 路径：`backend/storage/event_signals.db.json`
- 内容：
  - `updatedAt`
  - `count`
  - `items`（标准化事件记录）

读写机制：
- 启动时从数据库加载已采集事件。
- 每轮采集完成后去重并原子写入数据库。
- `ingestion/status` 中返回数据库统计信息（路径、更新时间、记录数）。

---

## 4) 会员调用接口（已实现）

## Free / Pro（API Key）
- `GET /api/v1/public/events`
- `GET /api/v1/pro/events`（`X-API-Key` / `Bearer`）

## Member（登录令牌）
- `GET /api/v1/member/events`（`Authorization: Bearer <token>`）
  - 根据会员当前套餐自动返回对应层级数据（free/pro/desk）。
- `GET /api/v1/sources/catalog`
  - 返回权威来源、覆盖范围、延迟目标、优先级。
- `GET /api/v1/ingestion/status`
  - 返回采集运行状态 + 数据库状态。
- `POST /api/v1/ingestion/refresh`
  - 手动触发一次立即采集。

---

## 5) 下一步建议（生产化）

1. 把本地数据库迁移为 PostgreSQL（并加唯一索引 `event_id`）。
2. 为来源增加重试、退避、失败告警（Slack/邮件）。
3. 建立事件去重规则库（按 `ticker + source + normalized_title + time_bucket`）。
4. 会员 API 增加速率限制与审计日志（API key 与 user token 维度）。

