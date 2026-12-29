# CODEX PROMPT 22 — 官方源状态中心（权威 + 时效）

## 目标
- 强化“官方源优先”的产品信任感
- 让用户一眼看到数据新鲜度与来源质量
- 为后续会员定价提供“实时性”可视证据

## 修改文件
- `frontend/src/components/SourceStatusPanel.jsx`
- `frontend/src/components/tabs/CalendarTab.jsx`
- `frontend/src/services/api.js`（仅在字段映射不足时补充）

## 实现要求

1) **SourceStatusPanel 增加状态维度**
- 在每个数据源行显示：
  - 权威级别（官方 / 准官方 / 第三方）
  - 目标延迟（实时 / ≤5分钟 / ≤15分钟）
  - 采集状态（正常 / 延迟 / 异常）
- 采集状态规则（基于 `lastRunAt` 与当前时间）：
  - `<= 5 min`：正常（绿）
  - `>5 && <=15 min`：延迟（黄）
  - `> 15 min`：异常（红）

2) **采集状态总览条**
- 在面板顶部增加汇总：
  - 本轮成功源数 / 总源数
  - 最后采集相对时间
  - 当前是否运行（running）

3) **日历页增加国家筛选**
- 在 `CalendarTab` 现有筛选基础上新增“国家/市场”筛选（ALL / US / JP / HK / CN）
- 列表视图与月格视图都受此筛选影响

4) **样式约束**
- 全部使用 Tailwind 现有风格，不引入新依赖
- 文案尽量短，避免信息密度过高

## 验收标准
- [ ] SourceStatusPanel 每行可见“权威级别 + 延迟目标 + 状态色标”
- [ ] 顶部可见成功源统计与最后采集时间
- [ ] Calendar 可按国家筛选，列表和月格同时生效
- [ ] `npm run build` 通过
