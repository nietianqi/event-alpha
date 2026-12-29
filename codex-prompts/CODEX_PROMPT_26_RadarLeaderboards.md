# CODEX PROMPT 26 — Dashboard 雷达榜单（4 大行动榜）

## 目标
- 把首页升级为“先看机会，再看细节”的雷达式入口
- 缩短用户从登录到发现可交易事件的时间

## 修改文件
- `frontend/src/components/EventRadarBoard.jsx`（新建）
- `frontend/src/components/tabs/DashboardTab.jsx`
- `frontend/src/App.jsx`

## 实现要求

1) **新增组件 EventRadarBoard**
- 展示 4 个榜单卡片：
  - 今日硬催化套利榜
  - 今日回购/资本回报榜
  - 今日事件预期差榜
  - 今日风险回避榜
- 每个榜单显示前 5 条：
  - ticker
  - 公司名
  - 事件类型
  - 评分/机会分

2) **数据来源**
- 使用当前 `eventsPayload.items`（App 里已有事件数据）
- 在 `App.jsx` 中 `useMemo` 计算 `radarBoards`
- 分类逻辑可基于 `category.code` 与风险标签：
  - 催化榜：`M_AND_A`, `BUYBACK`
  - 资本回报榜：`BUYBACK`, `DIVIDEND`
  - 预期差榜：`FUNDRAISING`, `SHAREHOLDER`, `POLICY`
  - 风险榜：`REGULATORY`, `SUSPENSION` 或 `direction=NEGATIVE`

3) **交互**
- 点击榜单条目：
  - 跳转 `events` Tab
  - 自动选中对应事件（`setSelectedEventId`）
  - 同步设置搜索词为 ticker（可选）

4) **空状态**
- 某榜单无数据时显示“暂无事件”

## 验收标准
- [ ] Dashboard 可见 4 个雷达榜单
- [ ] 每榜可点击跳转到 Events 并定位事件
- [ ] 空榜单有占位提示，不报错
- [ ] `npm run build` 通过
