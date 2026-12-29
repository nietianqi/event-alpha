# Event Alpha 技术文档（架构与实现）

## 1. 技术栈

- 后端：Java 17（JDK 原生 `HttpServer`，零第三方依赖）
- 前端：React + Vite
- 协议：REST JSON API
- 运行方式：单进程服务（MVP 阶段）

## 2. 架构概览

当前后端分为四层：

1. API 层（`api`）
- 负责路由、参数解析、鉴权、错误处理、CORS

2. 业务层（`data/PlatformService`）
- 聚合 seed 数据与自动采集数据
- 提供筛选、排序、分页、分层投影（free/pro）

3. 采集层（`data/source`）
- `IngestionService` 统一调度
- 多个 `ExternalEventCollector` 实现具体数据源采集

4. 领域模型层（`model`）
- 统一事件模型 `EventSignal`
- 评分模型 `ScoreBreakdown`

## 3. 关键数据流

### 3.1 采集流

1. `PlatformService` 初始化时启动 `IngestionService`  
2. 调度器立即执行一次 `refreshOnce()`  
3. 依次调用所有 collector 的 `collect()`  
4. 结果去重后写入 `collectedEvents`  
5. 每 15 分钟重复执行  
6. 采集状态写入 `status` 并可通过 API 查询

### 3.2 查询流

1. API 接收请求并解析 query 参数  
2. `PlatformService` 在 merged 数据集上进行过滤/排序/分页  
3. 根据 free/pro 调用不同投影方法  
4. 返回标准 JSON 响应

## 4. 采集器设计

采集接口：
- `ExternalEventCollector`
  - `String name()`
  - `List<EventSignal> collect()`

当前采集器：
- `SecEdgarAtomCollector`（SEC Atom：8-K、SC 13D）
- `JpxTdnetCollector`（TDnet 英文公告页面解析）
- `HkexNewsJsonCollector`（HKEXnews JSON feed）
- `CninfoAnnouncementCollector`（CNINFO 公告查询接口）

共用组件：
- `CollectorEventFactory`：统一事件构造、分类、方向、评分生成
- `MiniJsonParser`：轻量 JSON 解析（零依赖）

## 5. API 设计

### 5.1 核心接口（前端消费）
- `GET /api/dashboard`
- `GET /api/events`
- `GET /api/events/{id}`
- `GET /api/calendar`
- `GET /api/watchlist`
- `GET /api/brief`
- `GET /api/alerts`
- `GET /api/templates`

### 5.2 用户分层接口（对外）
- `GET /api/v1/public/events`
- `GET /api/v1/pro/events`
- `GET /api/v1/ingestion/status`

### 5.3 鉴权机制
- `ApiKeyRegistry` 读取：
  - 环境变量 `EVENT_ALPHA_PRO_KEYS`
  - 内置 demo key：`demo-pro-key`
- 支持三种传参：
  - `X-API-Key`
  - `Authorization: Bearer <key>`
  - `apiKey` query 参数

## 6. Free / Pro 投影差异

Free：
- 字段裁剪（轻量结构）
- `publishedAt` 延迟 15 分钟
- 过滤 `manualReview=true`
- 查询上限更低

Pro：
- 完整 `EventSignal` 对象
- 近实时时间戳
- 包含人工复核事件
- 查询上限更高

前端接入策略（已实现）：
- 事件页支持 Free / Pro 模式切换
- Pro 模式支持 API Key 输入与 401 友好提示
- Pro 鉴权失败时自动回退到 Free 数据，保障页面可用性

## 7. 错误处理与稳定性

统一错误处理：
- 参数错误：`400`
- 未认证：`401`
- 路径不存在：`404`
- 未预期异常：`500`

每个采集源独立容错：
- 单个源失败不会阻断其他源
- 状态接口可见失败详情（截断后输出）

## 8. CORS 与跨端调用

当前 CORS：
- `Access-Control-Allow-Origin: *`
- `Access-Control-Allow-Methods: GET, OPTIONS`
- `Access-Control-Allow-Headers: Content-Type, X-API-Key, Authorization`

可支持浏览器直接调用 Pro API（带 Key Header）。

## 9. 运行与验证

后端编译运行：

```powershell
$sourceFiles = Get-ChildItem -Path backend\src -Filter *.java -Recurse | Select-Object -ExpandProperty FullName
New-Item -ItemType Directory -Force -Path backend\out | Out-Null
javac -encoding UTF-8 -d backend\out $sourceFiles
java -cp backend\out com.eventalpha.Application
```

验证命令：

```bash
curl "http://localhost:8080/api/v1/ingestion/status"
curl "http://localhost:8080/api/v1/public/events?limit=10"
curl -H "X-API-Key: demo-pro-key" "http://localhost:8080/api/v1/pro/events?limit=10"
```

## 10. 扩展建议（工程）

1. 引入持久化（PostgreSQL + Redis）
2. 增加限流与配额（按 key 维度）
3. 增加任务重试与熔断策略
4. 接入结构化日志与指标（请求量、失败率、采集延迟）
5. 增加 OpenAPI 规范与 SDK 自动生成
