# Batch 03 总览（事件驱动业务升级）

本批围绕“官方源 + 事件识别引擎 + 套利计算器 + 预警订阅”落地，目标是把网站从资讯展示升级为可决策平台。

| # | 文件 | 目标 | 复杂度 |
|---|---|---|---|
| 22 | `CODEX_PROMPT_22_OfficialSourceHub.md` | 官方源状态升级（权威级别 + 时效告警 + 国家过滤） | ⭐⭐ |
| 23 | `CODEX_PROMPT_23_EventEngine_ScoringV2.md` | 机会分/风险分评分引擎 V2（前后端联动） | ⭐⭐⭐⭐ |
| 24 | `CODEX_PROMPT_24_ArbitrageCalculator.md` | 现金并购/换股并购套利计算器面板 | ⭐⭐⭐ |
| 25 | `CODEX_PROMPT_25_AlertAndWatchlistPersistence.md` | 全局提醒与个股规则持久化 + 保存反馈 | ⭐⭐⭐ |
| 26 | `CODEX_PROMPT_26_RadarLeaderboards.md` | Dashboard 四大雷达榜单 + 点击跳转事件流 | ⭐⭐⭐ |

---

## 推荐顺序

1. `#25`（先把“可操作行为”落库）  
2. `#24`（让事件可计算）  
3. `#26`（让首页可发现）  
4. `#22`（让数据可信可观测）  
5. `#23`（最后做评分 V2，避免前置返工）

---

## 全量验收（每个 Prompt 合并后都执行）

```bash
cd frontend
npm run build
```

如有后端改动，再追加：

```bash
cd backend
./gradlew test
```

（若当前项目未配置 gradle wrapper，则以现有后端启动/编译命令替代）
