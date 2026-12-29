# Event Alpha 今日交付路线（2026-03-17）

> 目标：在今天内完成“可上线演示”的业务与体验关键改进，重点覆盖业务闭环、UI可用性、免费/付费分层体验一致性。

## 1. 今日必须完成（Definition of Done）

到今天结束时，以下必须全部完成：

1. 编码与文案可读性修复完成（前后端无乱码）。
2. 前端接入免费/付费 API 分层调用（含 Pro Key 输入与错误提示）。
3. 移动端导航与事件页可用（手机宽度不挤压、不遮挡、可顺畅浏览）。
4. 文档更新完成（业务、技术、接口、协作交接）。
5. 冒烟验证通过（后端编译 + 前端构建 + 关键 API/页面流程）。

---

## 2. 当天排期（Asia/Tokyo）

### 阶段 A（1.5h）基础稳定
- 修复乱码文本（`backend` seed 文本、`frontend` 标签文案、按钮符号）。
- 统一页面中英文策略（先中文主界面，必要处保留英文术语）。
- 快速回归：确保事件列表/详情渲染正常。

验收：
- 页面中无 `Ã / â / ðŸ` 等乱码字符。
- 事件详情关键字段可读。

### 阶段 B（2h）业务闭环（免费/付费）
- 前端 API 层新增：
  - `getPublicEvents()`
  - `getProEvents(apiKey)`
- 事件页新增“访问模式”切换：
  - Free（默认）
  - Pro（输入 API Key）
- 增加 Pro 鉴权失败提示（401 友好文案 + 回退 Free）。

验收：
- Free 模式拉取 `/api/v1/public/events`。
- Pro 模式可用 `demo-pro-key` 拉取 `/api/v1/pro/events`。
- 无 key 或错误 key 时有明确提示，不影响页面基本可用。

### 阶段 C（2h）移动端体验优化
- `TopNav` 改为响应式：
  - 小屏：折叠菜单 + 搜索输入缩短
  - 中大屏：保留横向 tab
- 事件页布局优化：
  - 小屏单栏（先列表后详情）
  - 大屏双栏
- 分页、筛选、详情卡片在手机上保证可点击与可滚动。

验收：
- 375px 宽度下可完成：搜索 -> 筛选 -> 选事件 -> 看详情。
- 无横向溢出、无遮挡。

### 阶段 D（1h）文档与审阅输出
- 更新/补充文档：
  - `docs/business-logic-and-api.md`
  - `docs/technical-architecture.md`
  - `docs/model-review-brief.md`
- 增加“今日变更摘要”段落，便于模型审阅。

验收：
- 文档中出现本次改动的接口、行为和验证命令。

### 阶段 E（0.5h）最终验证
- 后端：`javac` 编译 + API 冒烟。
- 前端：`npm run build`。
- 手工检查核心流程（Dashboard / Events / Pro API / Mobile）。

验收：
- 构建通过，关键流程可演示。

---

## 3. 分工建议（Codex × Claude）

- Codex：
  - 后端接口与数据契约
  - 前端 API 接入与状态逻辑
  - 文档与验收脚本
- Claude Code：
  - 导航与事件页响应式样式
  - 交互细节与视觉一致性

交接必须附：
- 影响文件清单
- 已验证命令
- 未完成项和风险

---

## 4. 风险与降级策略（今天内）

风险 1：多处乱码修复范围大  
降级：先修用户可见高频路径（TopNav、事件详情、核心 seed 文本）。

风险 2：Pro 模式引入后状态复杂  
降级：先做“页面级模式切换”，不做复杂权限中心。

风险 3：移动端改动影响桌面布局  
降级：采用 Tailwind 断点最小改动，不重写组件结构。

---

## 5. 今日交付清单（收尾时逐项勾选）

- [x] 字符编码与文案修复完成
- [x] 前端 Free/Pro API 模式切换完成
- [x] Pro Key 输入与错误提示完成
- [x] 手机端导航与事件页可用
- [x] 文档同步完成
- [x] 编译/构建/冒烟验证完成

---

## 6. 验证命令模板

后端：
```powershell
$sourceFiles = Get-ChildItem -Path backend\src -Filter *.java -Recurse | Select-Object -ExpandProperty FullName
New-Item -ItemType Directory -Force -Path backend\out | Out-Null
javac -encoding UTF-8 -d backend\out $sourceFiles
java -cp backend\out com.eventalpha.Application
```

接口：
```bash
curl "http://localhost:8080/api/v1/public/events?limit=5"
curl -H "X-API-Key: demo-pro-key" "http://localhost:8080/api/v1/pro/events?limit=5"
curl "http://localhost:8080/api/v1/ingestion/status"
```

前端：
```powershell
cd frontend
npm.cmd run build
npm.cmd run dev
```
