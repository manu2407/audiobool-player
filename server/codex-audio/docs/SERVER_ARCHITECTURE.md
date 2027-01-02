# Server & Data Pipeline Architecture

This document covers the Express backend (`server.ts`), upstream LibexDB proxy routing, caching, normalization, error handling, and how server data connects to client-side Bayesian ranking.

---

## 1. Runtime Architecture (`server.ts`)

The backend is a single-process Node.js + Express server listening on **`PORT` (default `3000`, bound to `0.0.0.0`)**:

- **Development Mode** (`NODE_ENV !== 'production'` or missing `dist/`):
  - Dynamically imports Vite (`createServer({ server: { middlewareMode: true }, appType: 'spa' })`) and mounts `vite.middlewares` after all `/api/*` routes.
  - Started via `npm run dev` (`tsx server.ts`).
- **Production Mode** (`NODE_ENV === 'production'` and `dist/` exists):
  - Serves the compiled SPA from `dist/` via `express.static(distPath)` with a catch-all `app.get('*', ...)` fallback to `dist/index.html`.
  - Started via `npm run start` (`node server.ts`).

Why a server-side proxy instead of direct browser requests to `https://libexdb.com`?
1. Avoids browser CORS restrictions and hides upstream quirks behind a stable JSON contract.
2. Applies response normalization and deduplication once before hitting the React client.
3. Adds server-side caching, request timeouts, and graceful fallbacks.

---

## 2. Caching & Upstream Fetch Policy

All upstream calls go through `fetchLibexJson<T>(urlPath, timeoutMs = 9000)`:

| Mechanism | Implementation | Behavior |
| --- | --- | --- |
| **In-memory TTL cache** | `Map<string, { expiresAt, data }>` keyed by exact `urlPath` | `CACHE_TTL_MS = 5 * 60 * 1000` (5 minutes). Expired entries are deleted on read. |
| **Memory bound** | `if (cache.size > 300)` | Evicts the oldest inserted key (FIFO via `cache.keys().next().value`) before inserting new entries. |
| **Upstream timeout** | `AbortController` + `setTimeout(..., 9000)` | Aborts hung upstream requests after 9 seconds and cleans up the timer in `finally`. |
| **Headers** | `Accept: application/json`, `User-Agent: LibexDB-Discovery-Studio/1.0` | Identifies the proxy cleanly to `https://libexdb.com`. |

---

## 3. Data Normalization Pipeline (`normalizeBook`)

Upstream LibexDB records vary across endpoints and regions (e.g., nullable fields, duplicate author names such as `"Casualfarmer, Casualfarmer"`, inconsistent genre `type` vs `betterType`). Every book returned by `/api/libex/*` passes through `normalizeBook(raw)`:

1. **Defaults & Numeric Coercion**:
   - Missing titles fall back to `'Untitled Audiobook'`, regions to `'us'`, language to `'english'`, format to `'unabridged'`.
   - `rating` is validated (`typeof === 'number' && !Number.isNaN`) and rounded to 2 decimal places (`null` if missing).
   - `numRatings`, `numReviews` default to `0`; `lengthMinutes` stays `number | null`.
   - `summary` falls back across `summary || extendedProductDescription || description || ''`.
2. **Case-Insensitive Entity Deduplication**:
   - `authors`, `narrators`, and `genres` are passed through a `Map` keyed by `name.trim().toLowerCase()`. This eliminates upstream duplicates cleanly before rendering or graph indexing.
   - `genres` normalizes `betterType` to `'genre'` or `'tag'` (deriving `'genre'` when `type === 'Genres'`).
3. **Series Preservation**:
   - Keeps `{ asin, name, position }` for every named series entry so listening-order sorting and live series expansion (`GET /api/libex/series/:asin/books`) work reliably.

---

## 4. REST API Endpoints

| Route | Query / Path Params | Upstream `libexdb.com` Endpoint | Purpose & Notes |
| --- | --- | --- | --- |
| `GET /api/health` | — | — | Returns `{ status: 'ok', upstream }` for liveness checks. |
| `GET /api/libex/stats` | `?region=` | `/db/stats` | Fetches global indexed audiobook/author/narrator counts. |
| `GET /api/libex/search` | `?q=&author=&narrator=&series=&genre=&language=&region=&rating_better_than=&longer_than=&shorter_than=&limit=` | **3-tier smart router** (see below) | Powers live search in Explore, Command Palette (`Ctrl+K`), and Catalogue. Clamps `limit` to `1..40`. Filters out duration-less podcasts. |
| `GET /api/libex/new-releases` | `?region=us&limit=12` | `/db/new-releases?days=30&...` | Fetches recent English audiobooks (`content_type=Product`, `longer_than=300`, cover required). **Fallback:** if `/db/new-releases` fails, falls back to `/db/book?sort=releaseDate&order=desc`, then `{ books: [], source: 'fallback' }`. |
| `GET /api/libex/book/:asin` | `:asin`, `?region=us` | `/db/book/:asin?region=` | Fetches region-specific edition metadata (used by Regional Editions switcher in `BookInspector`). |
| `GET /api/libex/book/:asin/chapters` | `:asin`, `?region=us` | `/db/book/:asin/chapters?region=` | Fetches live chapter titles and millisecond timestamps (`404` returns `{ chapters: [] }`). |
| `GET /api/libex/author/:asin/books` | `:asin`, `?region=us` | `/db/author/:asin/books?...` | Returns up to 24 English audiobooks by an author ASIN (powers Graph live expansion). |
| `GET /api/libex/series/:asin/books` | `:asin`, `?region=us` | `/db/series/:asin/books?...` | Returns up to 30 English volumes in a series ASIN (powers Series Universe sync & Graph expansion). |
| `GET /api/libex/narrator/books` | `?name=&region=us` | `/db/narrator/books?name=...` | Requires `name` (`400` if missing). Returns up to 20 English audiobooks for a narrator. |

### How the 3-Tier `/api/libex/search` Router Works

Upstream `libexdb.com` exposes three distinct search endpoints with different filter capabilities. `server.ts` selects the best one automatically:

1. **Fast Keyword Search (`/search`)**:
   - Used when `q` is present and no structured filter (`genre`, `rating_better_than`, `longer_than`, `shorter_than`) is set.
   - Best relevance for free-text queries (optional `author` / `narrator` narrowing).
2. **Structured Entity Search (`/db/search/books`)**:
   - Used when filtering by `author`, `narrator`, or `series` (with or without `q`) and no `genre` filter is set.
3. **Full Catalogue Filter Query (`/db/book`)**:
   - Used whenever `genre`, `rating_better_than`, `longer_than`, or `shorter_than` filters are active.
   - Enforces `content_type=Product`, sorts by `releaseDate desc`, and maps `author` → `author_name`, `series` → `series_name`.

---

## 5. Client-Side Data Hydration & Ranking (`src/services/libexApi.ts` & `src/utils/rankings.ts`)

1. **Instant First Paint + Live Merge**:
   - On startup, `src/App.tsx` loads 36 curated real LibexDB audiobooks from `src/data/seedCatalog.json` (deduplicated identically to `server.ts`), then asynchronously hydrates global stats (`/api/libex/stats`) and recent releases (`/api/libex/new-releases`).
   - Any live API query merges into `catalog` by `asin` (`mergeLiveBooks`), preserving existing records while enriching fields.
2. **Bayesian Quality-Adjusted Ranking (`src/utils/rankings.ts`)**:
   - Prevents low-volume outliers (e.g., 4.92★ with 12 ratings) from beating high-consensus classics (e.g., 4.84★ with 74,000 ratings):
     $$WR = \frac{v}{v + m} \cdot R + \frac{m}{v + m} \cdot C$$
     - $R$: book's raw star rating
     - $v$: book's rating count (`numRatings`)
     - $C$: catalog mean rating (`computeCatalogMeanRating`)
     - $m$: shrinkage prior confidence threshold (default `1500`, configurable in Rankings to `100`, `500`, `1500`, or `5000`).
3. **Local Persistence**:
   - Saved lists (`libexdb_collections_v1`), recently previewed titles (`libexdb_recent_books_v1`), and recent queries (`libexdb_recent_queries_v1`) are stored in `window.localStorage`.

---

## 6. Running & Verifying Locally

```bash
# Start full-stack dev server (Express API + Vite SPA on http://localhost:3000)
npm run dev

# Build production bundle
npm run build

# Run TypeScript check
npm run lint

# Run pure logic unit tests (ranking & relationship engine)
npx --yes tsx --test src/utils/rankings.test.ts src/utils/graph.test.ts
```
