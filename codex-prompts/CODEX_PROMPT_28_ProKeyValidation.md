# CODEX PROMPT 28 — Pro Key 真实校验与权限门禁

## 目标
- 将当前 demo 化的 Pro 访问切换为“先验证、再切换”的真实流程
- 清晰区分 Free / Pro / Member 权益，避免用户误解

## 修改文件
- `backend/src/com/eventalpha/api/EventAlphaServer.java`
- `backend/src/com/eventalpha/api/ApiKeyRegistry.java`
- `frontend/src/services/api.js`
- `frontend/src/App.jsx`
- `frontend/src/components/tabs/EventsTab.jsx`
- `frontend/src/components/StrategyAndPricing.jsx`（可选：展示权益说明）

## 实现要求

1) **新增 Pro Key 验证接口**
- `POST /api/v1/auth/validate-key`

输入：
- `apiKey`

输出建议：
- `valid`（boolean）
- `tier`（`pro` / `desk` / `invalid`）
- `message`
- `capabilities`（可选，如 `maxLimit`, `realtime`, `export`）

2) **ApiKeyRegistry 增强**
- 增加 key 元数据解析能力（至少 tier）
- 保持向后兼容：旧 key 仍可验证为 `pro`
- demo key 可保留为开发环境专用，但在 UI 明确标识“仅演示”

3) **前端切换流程改造（EventsTab）**
- 用户选择 Pro 时，不直接请求 Pro events
- 先调用 `validate-key`：
  - valid=true：切换 Pro，并清空错误
  - valid=false：保持 Free，显示错误文案
- 校验过程中按钮/输入有 loading 态（避免重复点击）

4) **App 层门禁**
- `accessMode === 'pro'` 前必须满足：
  - member 登录且 plan >= pro，或
  - validate-key 通过
- 若 Pro 请求返回 401，自动回退 Free 并提示原因（保留现有行为）

5) **文案与体验**
- Pro 输入框 placeholder 不再强依赖 `demo-pro-key`
- 错误文案明确：
  - 无效 key
  - key 权限不足
  - 网络/服务异常

## 验收标准
- [ ] 输入无效 key 无法进入 Pro 模式
- [ ] 输入有效 key 后进入 Pro，数据请求走 `/api/v1/pro/events`
- [ ] Pro 返回 401 时自动回退 Free 且有提示
- [ ] 校验中按钮有 `处理中…` 状态
- [ ] `npm run build` 与后端编译通过
