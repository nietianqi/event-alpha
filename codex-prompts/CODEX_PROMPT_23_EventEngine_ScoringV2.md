# CODEX PROMPT 23 — 事件评分引擎 V2（机会分 + 风险分）

## 目标
- 从“静态分数展示”升级为“可解释评分”
- 评分可拆解、可复盘、可用于榜单与提醒排序

## 修改文件
- `backend/src/com/eventalpha/model/ScoreBreakdown.java`
- `backend/src/com/eventalpha/model/EventSignal.java`
- `backend/src/com/eventalpha/data/source/CollectorEventFactory.java`（或等价评分入口）
- `frontend/src/components/EventFeed.jsx`
- `frontend/src/components/EventDetailCard.jsx`

## 实现要求

1) **后端评分结构扩展**
- 在现有 `ScoreBreakdown` 基础上新增：
  - `impact`
  - `certainty`
  - `speed`
  - `liquidity`
  - `riskPenalty`
  - `hedgeCost`
  - `opportunity`（0~100）
- 保留原字段兼容前端，不做破坏性删除

2) **评分计算规则（V2）**
- 采用可解释公式：
  - `base = impact*0.30 + certainty*0.25 + speed*0.20 + liquidity*0.25`
  - `opportunity = round(clamp(base - riskPenalty*0.6 - hedgeCost*0.4, 0, 100))`
- `total` 可继续保留历史算法，或逐步迁移到 `opportunity`

3) **前端展示**
- EventFeed 卡片新增“机会分”小标签（例如：`机会分 78`）
- EventDetailCard 评分区新增拆解行：
  - 影响 / 确定性 / 时效 / 流动性 / 风险惩罚 / 对冲成本
- 当字段缺失时显示 `--`，不得报错

4) **排序逻辑**
- Events 默认排序可继续用 `score`，但新增可选排序 `opportunity`

## 验收标准
- [ ] 后端返回 `score.opportunity` 与分项字段
- [ ] EventFeed 与 EventDetailCard 均显示机会分
- [ ] 缺失字段时页面稳定，无白屏
- [ ] `npm run build` 通过
