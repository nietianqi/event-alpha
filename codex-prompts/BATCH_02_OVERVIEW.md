# Batch 02 总览（最终版，可并行）

以下 5 份 Prompt 为第二批最终任务，按你的确认版本整理：

| # | 文件 | 内容 | 复杂度 |
|---|---|---|---|
| 06 | `CODEX_PROMPT_06_FilterPresets.md` | 时间预设芯片 + 日期范围（今日/近3天/本周/本月/全部 + date input） | ⭐⭐ |
| 07 | `CODEX_PROMPT_07_CalendarGridView.md` | 日历月格视图（纯 Tailwind，周日起，今天蓝点，事件小圆点，上下翻月） | ⭐⭐⭐ |
| 08 | `CODEX_PROMPT_08_WatchlistAlertBuilder.md` | 自选股提醒规则编辑器（accordion 展开，目标价 input，评级 select，事件推送 toggle） | ⭐⭐⭐ |
| 09 | `CODEX_PROMPT_09_SimilarCasesLinkThrough.md` | 相似案例点击跳转（button/div 条件 tag，hover 蓝色，→ 箭头，调用 onSelectSimilar） | ⭐⭐ |
| 10 | `CODEX_PROMPT_10_SignalPerformanceDashboard.md` | 信号历史表现面板（胜率进度条 × 6 分类，评级平均收益 2×2，摘要数字） | ⭐ |

---

## 并行执行建议

- 可直接分配给 5 个模型并行开发。
- 合并顺序建议：`#06 -> #07 -> #08 -> #09 -> #10`
- 合并后统一执行一次：
  - `npm run build`
  - `npm run lint`（如项目已配置）

---

## 备注

- `codex-prompts` 目录下存在历史同编号文档（不同主题）。本次以本文件列出的 5 份为准。
