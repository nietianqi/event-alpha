# CODEX PROMPT 15 — 布局修复（Brief 迁移 + Profile 简化）

## 目标
- 解决提醒与简报位置混乱
- 统一套餐升级入口
- 强化 Watchlist 与 Alerts 的职责区分

## 修改文件
- `frontend/src/components/tabs/DashboardTab.jsx`
- `frontend/src/components/tabs/AlertsTab.jsx`
- `frontend/src/components/tabs/WatchlistTab.jsx`
- `frontend/src/components/tabs/ProfileTab.jsx`
- `frontend/src/components/tabs/StrategyTab.jsx`
- `frontend/src/App.jsx`

## 核心实现要求
1. `BriefPanel` 从 Alerts 移到 Dashboard（位于 SignalPerformance 后）
2. Alerts 页面保留全局规则编辑 + AlertsPanel，全宽单列
3. Watchlist 顶部文案明确“每只股票提醒”
4. Profile 套餐区仅保留：
   - 当前套餐 badge
   - “查看套餐详情”按钮（跳转 `strategy`）
5. Strategy 保留为唯一完整套餐升级页

## 验收
- [ ] Dashboard 底部显示 BriefPanel
- [ ] Alerts 不再显示 BriefPanel
- [ ] Profile 套餐区精简并可跳转
- [ ] Watchlist/Alerts 文案职责清晰
- [ ] `npm run build` 通过
