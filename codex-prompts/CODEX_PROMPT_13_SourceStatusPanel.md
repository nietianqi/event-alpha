# CODEX PROMPT 13 — Dashboard 数据源状态面板

## 目标
- Dashboard 底部展示“数据源状态”
- 展示采集计数、最后采集时间、各市场数据源延迟/覆盖/权威性
- 支持手动触发采集刷新

## 修改文件
- `frontend/src/components/SourceStatusPanel.jsx`（新增）
- `frontend/src/components/tabs/DashboardTab.jsx`
- `frontend/src/services/api.js`

## 接口
- `GET /api/v1/ingestion/status`
- `GET /api/v1/sources/catalog`
- `POST /api/v1/ingestion/refresh`

## 核心实现要求
1. 展示：
   - `seed/collected/merged`
   - `lastRunAt`（相对时间）
   - 4 市场来源明细行
2. 刷新按钮：
   - 点击调用 `/refresh`
   - 等待约 2 秒后重新拉取状态
   - 刷新中按钮禁用并显示 loading 文案
3. 兼容 catalog 结构：
   - 数组响应
   - `{ sources: [...] }` 响应

## 验收
- [ ] 可看到四市场来源信息
- [ ] 可看到采集计数和最后更新时间
- [ ] 刷新按钮可用且能刷新状态
- [ ] `npm run build` 通过
