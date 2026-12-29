# Batch 04 总览（增长与商业化执行）

本批围绕“把已上线能力变成稳定可收费产品”展开，目标是完成从功能可用到业务可运营的跃迁。

| # | 文件 | 目标 | 复杂度 |
|---|---|---|---|
| 27 | `CODEX_PROMPT_27_NotificationPersistence.md` | 通知读状态持久化 + 历史提醒中心 | ⭐⭐⭐ |
| 28 | `CODEX_PROMPT_28_ProKeyValidation.md` | Pro API Key 真实校验 + 权益门禁 | ⭐⭐⭐ |
| 29 | `CODEX_PROMPT_29_RuleHitCenter.md` | 规则触发引擎 + 触发日志可解释 | ⭐⭐⭐⭐ |
| 30 | `CODEX_PROMPT_30_CommercialOpsFoundation.md` | 商业化运营底座（用量、导出分层、升级引导） | ⭐⭐⭐⭐ |

---

## 推荐执行顺序（按 Sprint）

### Sprint A（先稳定闭环）
1. `#27`：先让“通知”变成真正可追踪的系统能力  
2. `#28`：再把 Pro 鉴权做实，避免 demo 逻辑影响转化

### Sprint B（再强化决策与运营）
3. `#29`：把规则触发做成“可解释日志”，提升用户信任  
4. `#30`：补齐用量、导出与升级引导，支撑持续变现

---

## 全量验收（每个 Prompt 合并后执行）

```bash
cd frontend
npm run build
```

若后端有变动，再追加：

```powershell
$sourceFiles = Get-ChildItem -Path backend\src -Filter *.java -Recurse | Select-Object -ExpandProperty FullName
javac -encoding UTF-8 -d backend\out $sourceFiles
```

---

## 本批业务结果预期

- 用户侧：看到的不只是“有提醒”，而是“提醒为何触发、何时触发、是否已处理”
- 运营侧：能分清 Free/Pro/Premium 的权益边界，减少无效试用
- 商业侧：具备最小可用的“计费前置指标”（活跃、触发、导出、调用）
