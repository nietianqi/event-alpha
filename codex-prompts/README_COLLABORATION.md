# Claude × ChatGPT Codex 协作手册
## Event Alpha UI 改造 — 方案 B 执行指南

---

## 分工架构

```
┌──────────────────────────────────────────────────────────────────┐
│                       协作流水线                                    │
├─────────────────────┬────────────────────────────────────────────┤
│   Claude（分析/设计）  │  竞品研究 → 差距识别 → Prompt 规范文档生成    │
│   ChatGPT Codex（实现）│  按规范文档逐一实现组件 → 提交代码           │
│   Claude（审查）      │  Review Codex 输出 → 验收/打回/合并建议       │
└─────────────────────┴────────────────────────────────────────────┘
```

---

## 待执行的 Prompt 文档（优先级顺序）

| 优先级 | 文件名 | 改造内容 | 复杂度 | 依赖 |
|--------|--------|----------|--------|------|
| P1 | `CODEX_PROMPT_04_MobileBottomNav.md` | 移动端底部 Tab Bar | ⭐⭐ | 无 |
| P2 | `CODEX_PROMPT_05_NotificationCenter.md` | 通知中心下拉面板 | ⭐⭐ | 无 |
| P3 | `CODEX_PROMPT_02_ScoreRadarChart.md` | 7维评分雷达图 SVG | ⭐⭐⭐ | 无 |
| P4 | `CODEX_PROMPT_01_EventDetailCard_Tabs.md` | 详情卡 Tab 化 | ⭐⭐⭐ | P3（雷达图）|
| P5 | `CODEX_PROMPT_03_InfiniteScroll.md` | 事件流滚动加载 | ⭐⭐ | 无 |

> 建议 P1/P2/P3/P5 并行给 Codex，P4 等 P3 完成后再执行。

---

## 给 Codex 的系统提示（System Prompt 模板）

在将每个 Prompt 文档发给 Codex 时，附加以下系统提示：

```
你是一名 React 18 + Tailwind CSS v3 前端工程师，正在为 Event Alpha 金融研究平台实现 UI 改造。

技术栈约束：
- React 18 函数组件 + Hooks（useState, useEffect, useMemo, useRef）
- Tailwind CSS v3（所有样式通过 utility class，不写 inline style 除非必要）
- 无 CSS-in-JS，无新增 npm 依赖
- 代码风格：箭头函数，单引号，无分号（匹配项目现有风格）

文件路径约定：
- 组件：frontend/src/components/
- Tab 页面：frontend/src/components/tabs/
- 样式：frontend/src/styles/app.css（只有 @tailwind directives + 2个自定义类）

注意事项：
1. 所有动态 Tailwind class 使用 lookup map，不用模板字符串拼接
2. 保留现有的数据安全兜底（?? [] ?? {} 等）
3. Loading 和空状态（empty state）必须保留
4. 不修改 frontend/src/services/api.js

请严格按照 Prompt 文档中的规范实现，不要自作主张增加功能。
```

---

## Claude Review 检查清单

Codex 提交代码后，Claude 按以下顺序 Review：

### 正确性检查
- [ ] Props 接口是否与调用方匹配（不多不少）
- [ ] 数据安全兜底是否保留（`?? []`、`?? null` 等）
- [ ] Loading 和空状态是否完整

### Tailwind 合规检查
- [ ] 动态颜色类是否通过 lookup map（非模板字符串拼接）
- [ ] 是否有遗漏加入 safelist 的动态类
- [ ] 是否引入了非 Tailwind 的 CSS

### 依赖检查
- [ ] 是否有新增 npm 依赖
- [ ] 是否修改了 `api.js`

### 构建验证
```bash
cd frontend && npm run build
```
- [ ] 构建无报错、无警告（或警告已知且无害）

### 功能验证
- [ ] 对应 Prompt 文档的验收标准是否全部通过

---

## 项目当前状态（截至第二批 Prompt 生成时）

### 已完成 ✅
- [x] Tailwind CSS v3 安装配置
- [x] 顶部 Tab 导航（TopNav.jsx）
- [x] 6 个 Tab 页面（Dashboard/Events/Calendar/Watchlist/Alerts/Strategy）
- [x] 全套 Light 主题重构（所有组件）
- [x] Free/Pro 访问模式切换（AccessTierPanel）
- [x] 事件详情展开（EventDetailCard）
- [x] 7 维评分进度条
- [x] 时间线/相似案例/历史样本/翻译

### 第一批 Codex 实现 + Claude Review 结果

| # | 功能 | 状态 | Claude Fix |
|---|------|------|-----------|
| #01 | EventDetailCard Tab 化 | ✅ 通过 | 无 |
| #02 | 7 维评分雷达图 | ✅ 通过（已修复） | `getAngle`/`polarToCartesian` 移到组件外，修复 `useMemo` deps `[score, size]` |
| #03 | 事件流滚动加载 | ✅ 通过（已修复） | 新增 `useEffect([paging.offset])` → `scrollTop = 0`，解决筛选后不滚动顶部问题 |
| #04 | 移动端底部 Tab Bar | ✅ 通过 | 无 |
| #05 | 通知中心下拉面板 | ✅ 通过 | 无 |

**构建状态**：`npm run build` ✅ 49 modules, 192.57 kB (gzip 59.51 kB)

---

### 待实现（第二批 Codex Prompts）

| 优先级 | 文件名 | 改造内容 | 复杂度 | 依赖 |
|--------|--------|----------|--------|------|
| P1 | `CODEX_PROMPT_06_FilterPresets.md` | 事件筛选快速时间预设 + 日期范围 | ⭐⭐ | 无 |
| P2 | `CODEX_PROMPT_07_CalendarGridView.md` | 日历月格视图切换 | ⭐⭐⭐ | 无 |
| P3 | `CODEX_PROMPT_08_WatchlistAlertBuilder.md` | 自选股提醒规则编辑器 | ⭐⭐⭐ | 无 |
| P4 | `CODEX_PROMPT_09_SimilarCasesLinkThrough.md` | 相似案例点击跳转 | ⭐⭐ | 无 |
| P5 | `CODEX_PROMPT_10_SignalPerformanceDashboard.md` | 信号历史表现面板 | ⭐⭐ | 无 |

> P1/P2/P3/P4/P5 均无互相依赖，可**全部并行**给 Codex 执行。

---

## 文件变更矩阵

### 第一批（已完成）
| Prompt | 新建文件 | 修改文件 |
|--------|---------|---------|
| #01 | 无 | `EventDetailCard.jsx` |
| #02 | `ScoreRadarChart.jsx` | `EventDetailCard.jsx`（Scoring Tab） |
| #03 | 无 | `EventFeed.jsx` |
| #04 | `BottomTabBar.jsx` | `TopNav.jsx`, `App.jsx` |
| #05 | `NotificationDropdown.jsx` | `TopNav.jsx` |

### 第二批（待 Codex 执行）
| Prompt | 新建文件 | 修改文件 |
|--------|---------|---------|
| #06 | 无 | `EventFilters.jsx`, `App.jsx`, `EventsTab.jsx` |
| #07 | `CalendarGridView.jsx` | `CalendarTab.jsx` |
| #08 | 无 | `WorkbenchPanels.jsx`（WatchlistPanel） |
| #09 | 无 | `EventDetailCard.jsx`, `EventsTab.jsx` |
| #10 | `SignalPerformancePanel.jsx` | `DashboardTab.jsx` |

**第二批合并顺序建议：** #06 → #10 → #04/#08 → #09 → #07（先独立小改，后复杂组件）
