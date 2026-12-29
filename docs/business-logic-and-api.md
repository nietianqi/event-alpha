# Business Logic and API Guide

This document explains the current backend business workflow, automated data collection, and the public/pro API contract.

## 1. Business Logic Workflow

Event Alpha backend follows this pipeline:

1. Source ingestion
- Seed events are loaded from `SeedData` (US/JP/CN/HK baseline coverage).
- Automated ingestion runs every 15 minutes and pulls SEC EDGAR current filings (Atom feed).

2. Normalization
- Raw filings are normalized into the unified `EventSignal` schema:
  - market, ticker, company, event type, category, timestamp
  - direction, confidence, score breakdown, risk tags

3. Merge and dedupe
- Automated events are merged with seed events.
- Deduplication is performed by event ID.
- The merged stream is sorted by event time.

4. Scoring and filtering
- APIs support market/category/rating/query filtering.
- APIs support sort and paging controls.

5. Access-tier projection
- Free tier returns delayed + limited fields.
- Pro tier returns near-realtime + full event payload.

## 2. Automated Data Sources

Current automated sources:
- SEC EDGAR Atom current filings
  - form types: `8-K`, `SC 13D`
  - collector: `SecEdgarAtomCollector`
- JPX TDnet English announcement list
  - source: `https://www.release.tdnet.info/onsf/TDJFSearch_e/I_initial`
  - collector: `JpxTdnetCollector`
- HKEXnews latest listed-company JSON feed
  - source: `https://www1.hkexnews.hk/ncms/json/eds/lcisehk1relsde_1.json`
  - collector: `HkexNewsJsonCollector`
- CNINFO announcement query endpoint
  - source: `https://www.cninfo.com.cn/new/hisAnnouncement/query`
  - collector: `CninfoAnnouncementCollector`
- scheduler: `IngestionService`

Relevant code:
- `backend/src/com/eventalpha/data/source/SecEdgarAtomCollector.java`
- `backend/src/com/eventalpha/data/source/JpxTdnetCollector.java`
- `backend/src/com/eventalpha/data/source/HkexNewsJsonCollector.java`
- `backend/src/com/eventalpha/data/source/CninfoAnnouncementCollector.java`
- `backend/src/com/eventalpha/data/source/IngestionService.java`
- `backend/src/com/eventalpha/data/PlatformService.java`

Operational endpoint:
- `GET /api/v1/ingestion/status`

## 3. Tiered User API

### 3.1 Free API

Endpoint:
- `GET /api/v1/public/events`

Purpose:
- Public discovery and lightweight filtering.

Behavior:
- Delayed timestamp (`publishedAt` delayed by 15 minutes).
- Limited fields only.
- Manual-review events are excluded.
- `limit` max: 20.

### 3.2 Pro API

Endpoint:
- `GET /api/v1/pro/events`

Authentication:
- Header: `X-API-Key: <key>`
- or query: `?apiKey=<key>`
- or bearer: `Authorization: Bearer <key>`

Key configuration:
- env var: `EVENT_ALPHA_PRO_KEYS` (comma-separated)
- built-in demo key: `demo-pro-key`

Behavior:
- Near-realtime timestamps.
- Full `EventSignal` payload.
- Includes manual-review events.
- `limit` max: 100.

## 4. Query Parameters

Supported by both free/pro event APIs:
- `market`: `ALL | US | JP | CN | HK`
- `category`: category code or `ALL`
- `rating`: `ALL | A | B | C | D`
- `query`: text search on ticker/company/type/summary
- `sortBy`: `score | time`
- `sortDir`: `asc | desc`
- `limit`: integer (tier-specific max)
- `offset`: integer >= 0

## 5. Response Differences

### Free (`/api/v1/public/events`)

Each item includes:
- `id`
- `market`
- `ticker`
- `companyName`
- `eventType`
- `category`
- `publishedAt` (delayed)
- `direction`
- `rating`
- `scoreBand`
- `summary` (truncated)

### Pro (`/api/v1/pro/events`)

Each item includes:
- Full normalized event object (`EventSignal.toMap()`), including:
  - source fields
  - score breakdown
  - historical stats
  - timeline
  - similar cases
  - translations

## 6. Example Calls

### Free

```bash
curl "http://localhost:8080/api/v1/public/events?market=US&limit=10"
```

### Pro

```bash
curl -H "X-API-Key: demo-pro-key" \
  "http://localhost:8080/api/v1/pro/events?market=US&sortBy=time&sortDir=desc&limit=25"
```

### Pro (Bearer)

```bash
curl -H "Authorization: Bearer demo-pro-key" \
  "http://localhost:8080/api/v1/pro/events?market=JP&limit=10"
```

### Ingestion Status

```bash
curl "http://localhost:8080/api/v1/ingestion/status"
```

## 7. Error Conventions

- Invalid query parameters: `400`
- Missing/invalid pro API key on pro endpoint: `401`
- Not found path: `404`

Error body format:

```json
{
  "message": "...",
  "path": "/api/..."
}
```

## 8. Next Expansion Suggestions

1. Add persistent storage for collected events and ingestion checkpoints.
2. Add per-key quota/rate-limit and usage metrics.
3. Add replay/retry support for source failures.
4. Expose OpenAPI spec for direct SDK generation.
