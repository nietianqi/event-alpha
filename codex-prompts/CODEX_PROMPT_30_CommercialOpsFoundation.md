# CODEX PROMPT 30 — 商业化运营底座（用量、导出分层、升级引导）

## 目标
- 让 Free / Pro / Premium 的权益边界可视化、可运营
- 为后续计费与 B2B 输出建立最小指标面板

## 修改文件
- `backend/src/com/eventalpha/api/EventAlphaServer.java`
- `backend/src/com/eventalpha/auth/AuthService.java`
- `backend/src/com/eventalpha/data/store/`（可新增 usage 存储）
- `frontend/src/services/api.js`
- `frontend/src/components/tabs/ProfileTab.jsx`
- `frontend/src/components/tabs/EventsTab.jsx`
- `frontend/src/components/StrategyAndPricing.jsx`

## 实现要求

1) **新增会员用量接口**
- `GET /api/v1/member/usage`

返回字段建议：
- `plan`
- `periodStart` / `periodEnd`
- `apiCallsUsed` / `apiCallsLimit`
- `exportsUsed` / `exportsLimit`
- `alertsUsed` / `alertsLimit`
- `watchlistRulesUsed` / `watchlistRulesLimit`

2) **后端埋点（最小可用）**
- 在关键接口累加计数（按用户维度）：
  - events 请求次数
  - csv 导出次数
  - 规则写入次数
- 允许 guest 记录（便于漏斗观察）

3) **ProfileTab 展示“会员用量卡”**
- 展示当月已用/上限
- 达到 80% 时显示预警色
- 达到上限时显示升级 CTA

4) **EventsTab 导出分层**
- Free：允许基础导出（例如最近 N 条）
- Pro/Premium：完整导出 + 更多字段（可配置列）
- 达到导出上限时给出清晰文案与升级入口

5) **StrategyAndPricing 强化升级引导**
- 当用户命中权益上限时，显示对应升级建议文案
- 将“升级理由”绑定到实际限制（不是通用广告文案）

## 验收标准
- [ ] Profile 可看到当前套餐用量进度
- [ ] 超过阈值时有预警与升级引导
- [ ] Events 导出按套餐受限并有明确提示
- [ ] 后端可返回用量统计（至少 apiCalls/exports）
- [ ] `npm run build` 与后端编译通过
