# Event Alpha

跨中美日港的事件驱动研究与预警平台 MVP。

## 技术栈

- 后端：Java 17，基于 JDK 内置 `HttpServer`，零第三方依赖
- 前端：React + Vite
- 设计目标：支持手机、平板、桌面三端自适应

## 当前实现

### 后端 API

- `GET /api/health`
- `GET /api/dashboard`
- `GET /api/events`（支持 `limit / offset / sortBy / sortDir`）
- `GET /api/events/{id}`
- `GET /api/calendar`
- `GET /api/watchlist`
- `GET /api/brief`
- `GET /api/alerts`
- `GET /api/templates`

### 前端页面

- 首页 Hero 与合规定位
- 四市场总览面板
- 事件流筛选与详情页
- 关键事件日历
- 自选股 / 工作台
- 每日简报
- 提醒中心
- 策略模板与会员分层

## 本地运行

### 1. 启动 Java 后端

方式 A：直接运行批处理

```powershell
backend\run.cmd
```

方式 B：手动编译运行

```powershell
$sourceFiles = Get-ChildItem -Path backend\src -Filter *.java -Recurse | Select-Object -ExpandProperty FullName
New-Item -ItemType Directory -Force -Path backend\out | Out-Null
javac -encoding UTF-8 -d backend\out $sourceFiles
java -cp backend\out com.eventalpha.Application
```

默认端口：`8080`

### 2. 启动 React 前端

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

默认端口：`5173`

Vite 已配置代理到 `http://localhost:8080`。

## 目录结构

```text
backend/
  src/com/eventalpha/
    api/
    data/
    model/
frontend/
  src/
    components/
    services/
    styles/
```

## 说明

- 当前版本使用内置样本数据，方便先验证产品结构、交互和筛选逻辑。
- 数据源接口层已经按美国、日本、中国、香港四市场统一字段设计，后续可逐步接入 EDGAR、TDnet、HKEXnews、巨潮 / 交易所公告。
- MVP 刻意避免个性化投资建议表达，定位为研究工具、事件雷达与提醒平台。

## 模型审阅文档

- 给其他模型审阅用的说明文档：`docs/model-review-brief.md`
