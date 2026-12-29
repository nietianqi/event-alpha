# 同类型网站竞品梳理（功能 / 盈利模式 / UIUX / 用户体验）

更新时间：2026-03-18（JST）

## 1) 结论先行（今晚可执行）

1. **真正可付费的事件平台，都不是“新闻堆砌”**，而是「官方披露源 + 实时提醒 + 研究工作流」三件套。  
2. **盈利模式高度收敛**：`免费引流 + Pro订阅 + 团队/机构版`，并通过 API、导出、协作提升客单价。  
3. **UIUX 最关键不是“更花哨”**，而是三件事：  
   - 数据新鲜度可见（最后更新时间、采集状态）  
   - 用户动作闭环（看见事件 → 筛选/收藏 → 提醒/导出）  
   - 跨端一致（移动端快操作、桌面端高密度）  

---

## 2) 同类型网站对比（核心能力）

| 网站 | 核心功能 | 盈利模式 | 可借鉴 UIUX |
|---|---|---|---|
| Jisilu（集思录） | 可转债/套利数据、预警、日历、社区讨论 | 低价会员订阅（按月/年） | 强任务导向导航，交易场景入口密集 |
| CapEdge | SEC 文件实时提醒、保存搜索、公司关注、导出 | Free + Pro（订阅） | “提醒优先”的工作台，筛选与提醒深度绑定 |
| InsideArbitrage | 并购套利工具、日历、事件数据库、newsletter | 订阅制（Premium/Pro） | 事件策略型信息架构（按策略组织而非按新闻组织） |
| TipRanks | 多策略工具、研究评分、日历/筛选 | 多层订阅（Basic/Plus/Premium/Ultimate） | 套餐能力边界清晰，功能分层可理解 |
| Unusual Whales | 期权异动、流数据、实时提示、社区协同 | 订阅制（含年度优惠） | 高频数据产品的“实时感”设计（流式/刷新/告警） |
| AlphaSense | 企业级搜索、监控、摘要、Agentic Search | 企业销售（Seat/Team） | 研究工作流深度整合（搜索-摘录-监控） |
| AASTOCKS | 港股事件日历、公司行为、分红等 | 流量 + 增值 | 日历视图直观，适合留存入口 |
| Kabutan | 日本市场公告/财报/主题整合与解释 | 会员/流量 | 公告解释能力强，降低信息理解成本 |

---

## 3) 盈利模式拆解（对 Event Alpha 的启示）

### A. 主流模式
- **Freemium**：延迟数据 + 有限提醒（免费）→ 实时 + 全字段 + 高级筛选（Pro）
- **Pro/Desk 分层**：个人交易者与团队席位分开定价
- **B2B/API**：导出、Webhook、团队协作是高客单突破口

### B. 你当前最优路径（建议）
1. 继续保持 `Free / Pro / Desk` 三层。  
2. 把“**实时提醒 + 高级筛选 + 导出能力**”作为 Pro 最强卖点。  
3. Desk 强化 `API + 多席位 + 审计日志`，避免只卖“更多条数”。  

---

## 4) UIUX 与用户体验差距（按优先级）

## P0（立即影响留存）
- 事件流实时感：自动刷新状态、最后拉取时间、手动刷新  
- 通知可操作：点击通知直达事件上下文  
- 数据可信度：数据源状态、采集计数、更新时间可见

## P1（影响付费转化）
- 导出闭环：按当前筛选导出 CSV（研究复盘与团队协同的最小能力）  
- 可解释分层：免费与付费字段差异明确展示  
- 场景化入口：按策略模板进入事件流（并购、回购、财报、可转债）

## P2（成熟期）
- 事件备注 / 标注  
- 团队协作 / 分享链接  
- 多渠道真实推送（Email/Telegram/Discord）联动回执

---

## 5) 今晚已完成的代码完善

## 5.1 实时体验增强（对标 Unusual Whales / CapEdge）
- 增加事件流自动刷新（60s）开关
- 显示“最后拉取时间”
- 增加“立即刷新”按钮

实现文件：
- `frontend/src/App.jsx`
- `frontend/src/components/tabs/EventsTab.jsx`

## 5.2 研究工作流增强（对标 TipRanks / CapEdge）
- 增加“按当前筛选结果导出 CSV”

实现文件：
- `frontend/src/components/tabs/EventsTab.jsx`

---

## 6) 下一步代码任务（建议本周）

1. **策略模板一键带筛选**：从 Strategy 点击进入 Events 自动带上类别与评级。  
2. **通知去重策略升级**：基于 `eventId + source + minuteBucket` 合并重复提醒。  
3. **导出分层策略**：Free 导出基础字段，Pro 导出完整字段（与套餐权益对齐）。  
4. **日历-事件联动增强**：跳转后自动高亮对应事件并滚动定位。  

---

## 7) 信息来源（官方/一手页面）

- SEC EDGAR Search & Access：[https://www.sec.gov/search-filings](https://www.sec.gov/search-filings)  
- SEC data API：[https://www.sec.gov/search-filings/edgar-application-programming-interfaces](https://www.sec.gov/search-filings/edgar-application-programming-interfaces)  
- JPX Company Announcements（TDnet）：[https://www.jpx.co.jp/english/listing/disclosure/index.html](https://www.jpx.co.jp/english/listing/disclosure/index.html)  
- HKEXnews：[https://www.hkexnews.hk/](https://www.hkexnews.hk/)  
- 巨潮资讯（CNINFO）：[https://www.cninfo.com.cn/](https://www.cninfo.com.cn/)  
- 集思录会员页：[https://www.jisilu.cn/account/member/](https://www.jisilu.cn/account/member/)  
- CapEdge Features / Alerts / Pricing：  
  - [https://capedge.com/features](https://capedge.com/features)  
  - [https://capedge.com/features/sec-filing-alerts](https://capedge.com/features/sec-filing-alerts)  
  - [https://capedge.com/pricing](https://capedge.com/pricing)  
- InsideArbitrage：  
  - [https://www.insidearbitrage.com/](https://www.insidearbitrage.com/)  
  - [https://www.insidearbitrage.com/subscribe/premium/](https://www.insidearbitrage.com/subscribe/premium/)  
- TipRanks Pricing：[https://www.tipranks.com/pricing](https://www.tipranks.com/pricing)  
- Unusual Whales：  
  - [https://unusualwhales.com/](https://unusualwhales.com/)  
  - [https://docs.unusualwhales.com/features/2-options-flow/](https://docs.unusualwhales.com/features/2-options-flow/)  
  - [https://docs.unusualwhales.com/features/12-intelligence/](https://docs.unusualwhales.com/features/12-intelligence/)  
- AlphaSense Help Center：[https://www.alpha-sense.com/help/release-notes/](https://www.alpha-sense.com/help/release-notes/)  
- AASTOCKS Market Calendar：[https://www.aastocks.com/en/stocks/market/calendar.aspx](https://www.aastocks.com/en/stocks/market/calendar.aspx)  
- Kabutan：[https://kabutan.jp/](https://kabutan.jp/)  

