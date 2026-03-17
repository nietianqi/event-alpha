# Event Alpha - Model Review Brief

This document is intended for **another coding model** to review the current codebase and provide actionable findings.

## 1. Product Context

Event Alpha is an MVP for a cross-market event-driven research and alert platform.

Current scope:
- Java backend (JDK built-in `HttpServer`) serving JSON APIs.
- React frontend (Vite) for dashboard, event feed, detail view, watchlist, and strategy templates.
- Seed data only (no live exchange ingestion yet).

## 2. What Changed in This Iteration

Focus of this update:
- Backend now supports event feed pagination and sorting.
- Backend validates query parameters and returns `400` for invalid query input.
- Frontend now supports:
  - debounced query input,
  - paging controls,
  - sort controls,
  - request cancellation and timeout handling.
- Added this review brief to standardize external model review.

## 3. Review Goals

Please review with priority on:
1. Correctness: bugs, regressions, edge cases.
2. API contract quality: paging/sorting/filter behavior consistency.
3. Frontend state handling: race conditions, stale state, abort flow.
4. Error handling quality: user-visible errors and backend responses.
5. Maintainability: readability, complexity, coupling.

## 4. Key Files to Review

Backend:
- `backend/src/com/eventalpha/api/EventAlphaServer.java`
- `backend/src/com/eventalpha/data/PlatformService.java`

Frontend:
- `frontend/src/App.jsx`
- `frontend/src/services/api.js`
- `frontend/src/components/EventFilters.jsx`
- `frontend/src/components/EventFeed.jsx`
- `frontend/src/styles/app.css`

## 5. API Contract (Event Feed)

Endpoint:
- `GET /api/events`

Supported query parameters:
- `market`: `ALL | US | JP | CN | HK`
- `category`: event category code or `ALL`
- `rating`: `A | B | C | D | ALL`
- `query`: free-text search on ticker/company/type/summary
- `sortBy`: `score | time`
- `sortDir`: `asc | desc`
- `limit`: integer, range `[1, 100]`
- `offset`: integer, range `[0, Integer.MAX_VALUE]`

Response fields:
- `items`: paged event list
- `total`: total matched records before paging
- `paging`: `{ limit, offset, returned, hasNext }`
- `sort`: `{ sortBy, sortDir }`
- `facets`: dropdown options for frontend filters

Validation behavior:
- invalid query inputs should return `400` with `{ message, path }`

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
- whether sort fallback rules are intuitive for end users,
- whether pagination + selection behavior can confuse mobile users,
- whether API error payloads should include a stable error code.
