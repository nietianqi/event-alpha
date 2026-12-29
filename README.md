# Event Alpha

Cross-market event-driven research and alert platform MVP.

## Stack

- Backend: Java 17 (`HttpServer`, zero third-party dependencies)
- Frontend: React + Vite
- UX target: responsive for mobile, tablet, and desktop

## Local run

Backend (port 8080, needs JDK 17 or later):

```powershell
cd backend
.\run.ps1
```

Frontend (port 5173, forwards `/api` to the backend):

```powershell
cd frontend
npm.cmd install
npm.cmd run dev
```

Backend tests (local stand-ins for SEC, Stripe and SMTP; temporary folders only):

```powershell
cd backend
.\test.ps1
```

Frontend tests (needs no install):

```powershell
cd frontend
npm.cmd test
```

Only one backend may use a storage folder at a time. A second one refuses to start.

## Configuration

Copy `backend/config.example.properties` to `backend/config.local.properties` (git-ignored) and fill it in.
Environment variables with the same names win. Restart the backend after a change.

- `EVENT_ALPHA_SEC_CONTACT`: company name and contact email. SEC may refuse requests without it.
- `EVENT_ALPHA_SMTP_*`: mail server for sign-up codes. Without it, sign-up is closed.
- `EVENT_ALPHA_DEBUG_CODE=true`: shows sign-up codes in the page. Development only.
- `STRIPE_SECRET_KEY` and `STRIPE_WEBHOOK_SECRET`: both are needed before plans can be bought.
- `EVENT_ALPHA_REVIEWERS`: emails of the accounts that may review extracted terms.
- `EVENT_ALPHA_PUBLIC_URL`: the real https address of the site. Until it is set, search engines are kept out. See `docs/seo.md`.
- `EVENT_ALPHA_PRICE_SOURCE`: name of the licensed price provider. Daily CSV files go in `backend/storage/prices/<market>/<ticker>.csv`; the index is `_INDEX.csv`. The columns are listed in the example file.
- `EVENT_ALPHA_COLLECTORS`: `sec,jpx,cninfo` by default. With a live Stripe key the backend refuses to start while an unlicensed source is enabled.
- `EVENT_ALPHA_LICENSED_SOURCES`: sources other than SEC with a written commercial licence, for example `jpx`.
- `EVENT_ALPHA_SEC_BACKFILL_DAYS`: how many days the first run checks against the SEC daily index (default 7).

## APIs

The plan is decided on the server from the login token (`Authorization: Bearer <token>`) or API key. Guests get the free plan.

- Data: `GET /api/dashboard`, `/api/events`, `/api/events/{id}`, `/api/events/{id}/versions` (paid), `/api/events/export` (paid), `/api/calendar?month=`, `/api/brief`, `/api/templates`
- Data API: `GET /api/v1/public/events` (delayed), `GET /api/v1/pro/events` (`X-API-Key`, or a Desk login)
- Sources: `GET /api/v1/ingestion/status`, `POST /api/v1/ingestion/refresh`, `GET /api/v1/sources/catalog`
- Own rules (login): `GET|POST /api/v1/alerts/rules`, `POST /api/v1/alerts/rules/delete`, `GET|POST /api/v1/watchlist/rules`, `POST /api/v1/watchlist/rules/delete`
- Notifications (login): `GET /api/v1/notifications`, `POST /api/v1/notifications/read`, `POST /api/v1/notifications/read-all`
- Billing: `GET /api/v1/billing/plans`, `GET /api/v1/billing/orders`, `POST /api/v1/billing/checkout/start`, `POST /api/v1/billing/webhook/stripe`
- Research: `GET /api/v1/deals`, `GET /api/v1/performance`
- Email: `GET|POST /api/v1/email/settings`, `POST /api/v1/email/unsubscribe`
- Review (reviewers): `GET|POST /api/v1/review/terms`, `GET|POST /api/v1/review/audit`, `POST /api/v1/review/audit/start`, `GET /api/v1/review/operations`
- Pages for search engines (HTML): `GET /events`, `/events/{id}`, `/markets/{market}`, `/types/{type}`, `/stocks/{market}/{ticker}`, `/robots.txt`, `/sitemap.xml`
- Accounts: `POST /api/auth/send-code`, `/register`, `/login`, `/logout`, `GET|POST /api/auth/me`
- Operator: `GET /api/v1/metrics/funnel` (`X-Admin-Key`)

POST bodies are JSON.

## Docs

- Business features + monetization, master doc (CN): `docs/business-model-and-feature-spec.md`
- Search engine pages and launch steps (CN): `docs/seo.md`
- Current state (single source of truth): `docs/CURRENT_STATE.md`
- 30-day execution roadmap: `docs/roadmap-30-days-2026-03-18.md`
- Model review brief: `docs/model-review-brief.md`
- Business logic + API tier contract: `docs/business-logic-and-api.md`
- Business + feature spec (CN): `docs/business-and-feature-spec.md`
- Technical architecture (CN): `docs/technical-architecture.md`
- AI collaboration protocol: `docs/ai-collaboration-protocol.md`
- Today delivery roadmap: `docs/today-delivery-roadmap.md`
- Competitive analysis + business upgrade: `docs/competitive-analysis-and-business-upgrade-2026-03-17.md`
- Data sources + realtime + member API: `docs/data-sources-realtime-and-member-api.md`
- Function + business handbook (CN): `docs/project-function-and-business-handbook-2026-03-18.md`
- Technical handbook (CN): `docs/project-technical-handbook-2026-03-18.md`
