# Event Alpha - Model Review Brief

This document is intended for **another coding model** to review the current codebase and provide actionable findings.

## 1. Product Context

Event Alpha is an MVP for a cross-market event-driven research and alert platform.

Current scope:
- Java backend (JDK built-in `HttpServer`) serving JSON APIs.
- React frontend (Vite) for dashboard, event feed, detail view, watchlist, and strategy templates.
- Multi-source automated ingestion + seed data merge.

## 2. What Changed in This Iteration

Focus of this update:
- Added automated ingestion framework:
  - `IngestionService` scheduler (startup + every 15 minutes)
  - source collectors for SEC, JPX, HKEX, CNINFO
- Added tiered user APIs:
  - free endpoint with delayed + limited fields
  - pro endpoint with key auth + full fields
- Added ingestion status API for observability.
- Preserved legacy internal APIs for frontend compatibility.

## 3. Review Goals

Please review with priority on:
1. Ingestion robustness: parser breakpoints, source downtime handling, dedupe stability.
2. API tier boundary: free/pro field separation and auth checks.
3. Backward compatibility: existing `/api/events` behavior after service refactor.
4. Security and safety: key extraction, CORS headers, parameter validation.
5. Maintainability: collector extensibility and parsing complexity.

## 4. Key Files to Review

Backend:
- `backend/src/com/eventalpha/api/EventAlphaServer.java`
- `backend/src/com/eventalpha/api/ApiKeyRegistry.java`
- `backend/src/com/eventalpha/data/PlatformService.java`
- `backend/src/com/eventalpha/data/source/IngestionService.java`
- `backend/src/com/eventalpha/data/source/SecEdgarAtomCollector.java`
- `backend/src/com/eventalpha/data/source/JpxTdnetCollector.java`
- `backend/src/com/eventalpha/data/source/HkexNewsJsonCollector.java`
- `backend/src/com/eventalpha/data/source/CninfoAnnouncementCollector.java`
- `backend/src/com/eventalpha/data/source/MiniJsonParser.java`
- `backend/src/com/eventalpha/data/source/CollectorEventFactory.java`

Frontend:
- `frontend/src/App.jsx`
- `frontend/src/services/api.js`
- `frontend/src/components/EventFilters.jsx`
- `frontend/src/components/EventFeed.jsx`
- `frontend/src/styles/app.css`

## 5. API Contract (Event Feed)

Endpoints:
- `GET /api/events` (legacy/internal)
- `GET /api/v1/public/events` (free tier)
- `GET /api/v1/pro/events` (pro tier, API key required)
- `GET /api/v1/ingestion/status`

Supported query parameters:
- `market`: `ALL | US | JP | CN | HK`
- `category`: event category code or `ALL`
- `rating`: `A | B | C | D | ALL`
- `query`: free-text search on ticker/company/type/summary
- `sortBy`: `score | time`
- `sortDir`: `asc | desc`
- `limit`: free max `20`, pro max `100`
- `offset`: integer, range `[0, Integer.MAX_VALUE]`

Tier difference:
- Free item: limited fields + delayed `publishedAt` + excludes `manualReview=true`.
- Pro item: full `EventSignal` payload + near-realtime + includes manual review events.

Validation behavior:
- invalid query inputs should return `400` with `{ message, path }`
- missing/invalid pro API key should return `401`

## 6. How to Run

Backend:
```powershell
$sourceFiles = Get-ChildItem -Path backend\src -Filter *.java -Recurse | Select-Object -ExpandProperty FullName
New-Item -ItemType Directory -Force -Path backend\out | Out-Null
javac -encoding UTF-8 -d backend\out $sourceFiles
java -cp backend\out com.eventalpha.Application
```

Frontend:
```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

Build check:
```powershell
cd frontend
npm.cmd run build
```

## 7. Suggested Review Output Format

Please return findings in this format:

1. `[Severity]` Title
- File:
- Why this matters:
- Repro steps:
- Fix suggestion:

Use severity levels:
- `P0` critical
- `P1` high
- `P2` medium
- `P3` low

If no issues are found, explicitly say:
- `No blocking issues found` and list residual risks or testing gaps.

## 8. Optional Deep Checks

If time allows, also evaluate:
- whether multi-source source-specific parsing should add per-source circuit-breakers,
- whether event IDs should include source-native identifiers for replay safety,
- whether per-key quota/rate-limit is needed before public rollout.
