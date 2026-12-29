# CODEX PROMPT 24 — 套利计算器面板（现金并购 + 换股并购）

## 目标
- 让事件详情从“阅读”升级为“计算”
- 给用户直接可行动的收益/风险参考

## 修改文件
- `frontend/src/components/ArbitrageCalculatorPanel.jsx`（新建）
- `frontend/src/components/EventDetailCard.jsx`

## 实现要求

1) **新增组件：ArbitrageCalculatorPanel**
- 两个模式 Tab：
  - `cash`（现金并购）
  - `stock`（换股并购）
- 默认模式：如果事件类型包含并购/要约关键词则默认 `cash`，否则 `stock`

2) **现金并购计算**
- 输入字段：
  - 当前价 `currentPrice`
  - 要约价 `offerPrice`
  - 剩余天数 `daysToClose`
- 输出：
  - 毛利差 = `offerPrice - currentPrice`
  - 毛利率 = `毛利差 / currentPrice`
  - 年化利差 = `毛利率 * 365 / daysToClose`

3) **换股并购计算**
- 输入字段：
  - 目标股现价 `targetPrice`
  - 收购方现价 `acquirerPrice`
  - 换股比例 `exchangeRatio`
- 输出：
  - 隐含价值 = `acquirerPrice * exchangeRatio`
  - 折价/溢价 = `(隐含价值 - targetPrice) / targetPrice`

4) **UX 细节**
- 数值统一保留 2 位小数
- 输入非法或为空时显示 `--`
- 提示文案：计算结果仅供研究，不构成投资建议

5) **接入位置**
- 在 `EventDetailCard` 的 overview 区域末尾插入该组件
- 不影响原有 timeline/similarCases 区块

## 验收标准
- [ ] EventDetailCard 出现套利计算器
- [ ] 现金并购与换股并购模式可切换并正确计算
- [ ] 输入缺失时不报错、展示 `--`
- [ ] `npm run build` 通过
