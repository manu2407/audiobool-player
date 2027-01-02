# Relationship Engine Documentation

This document explains how LibexDB discovers, scores, renders, and expands relationships between audiobooks, authors, series, narrators, and genres — and whether relationships are **automatic** or **manual**.

---

## 1. Is It Manual or Automatic?

**It is 100% automatic by default — no manual linking is required.**

Every connection you see in:
- **Relationship Graph** (`src/views/RelationshipsView.tsx`)
- **Because You Explored [Title]** on Discover (`src/views/DiscoverView.tsx`)
- **More Like This** inside the Title Preview modal (`src/components/TitlePreviewModal.tsx`)
- **Metadata-Similar Titles** inside the Research Inspector (`src/components/BookInspector.tsx`)

is computed automatically at runtime from normalized audiobook metadata (`authors`, `series`, `narrators`, and `genres`) in `src/utils/graph.ts`.

When you pull new titles from the live LibexDB API (via Search, Series expansion, Author expansion, or Narrator expansion), they merge into the in-memory `catalog` state in `src/App.tsx`, and the graph **automatically re-links** them with zero manual intervention.

---

## 2. How Automatic Relationships Are Computed (`src/utils/graph.ts`)

### A. Similarity Scoring (`computeBookSimilarity`)

Given any focus audiobook `a` and candidate audiobook `b` (`a.asin !== b.asin`), the engine computes a weighted score and human-readable explanation tags (`reasons`):

| Signal | Match Rule (case-insensitive) | Weight | Example Reason |
| --- | --- | --- | --- |
| **Shared Series** | Overlapping `series[].name` | `+45` | `Same series: Dungeon Crawler Carl` |
| **Shared Author** | Overlapping `authors[].name` | `+30` | `Same author: Brandon Sanderson` |
| **Shared Narrator** | Overlapping `narrators[].name` | `+24` | `Narrated by Jeff Hays` |
| **Shared Genres / Tags** | Jaccard similarity `(|A ∩ B| / |A ∪ B|) × 30` | `0` to `+30` | `Shared tags: Fantasy, LitRPG` |

`findSimilarBooks(focusBook, catalog, limit)` filters out the focus book, keeps candidates with `score > 0`, and sorts by:
1. Highest `score` descending
2. Tie-breaker: highest `numRatings` descending

### B. Radial Graph Synthesis (`buildRelationshipGraph`)

`buildRelationshipGraph(focusBook, catalog, enabledEdges, maxPeerBooks = 10)` constructs a deterministic two-ring radial graph around the chosen focus book:

1. **Center Node `(520, 340)`**:
   - Node ID: `book:<asin>` (`isFocus: true`).
2. **Inner Ring — Direct Metadata Hubs (`innerRadiusX = 215, innerRadiusY = 165`)**:
   - Extracts up to 2 hubs per enabled relationship layer from the focus book:
     - `author:<lowercase-name>` (`Author`)
     - `series:<lowercase-name>` (`Series · #<position>`)
     - `narrator:<lowercase-name>` (`Narrator`)
     - `genre:<lowercase-name>` (`Genre / Theme`)
   - Deduplicates hubs by ID in a `Map<string, GraphNode>`, places them evenly around `-π/2` (top) clockwise, and connects `focusBook -> hub` with edge weight `2`.
3. **Outer Ring — Connected Peer Audiobooks (`outerRadiusX = 410, outerRadiusY = 285`)**:
   - Collects up to 4 highest-volume matching books per hub, plus up to 5 top results from `findSimilarBooks` when the `similar` layer is enabled.
   - Ranks candidate peers by number of shared hubs first, then `simScore`, keeping up to `maxPeerBooks` (default `10`).
   - Computes each peer's `preferredAngle` as the average angle of the inner hubs it connects to, then sorts peers by angle to **minimize edge crossings**.
   - Connects peers through their shared hubs (`hub -> peerBook`, weight `1.5`), or directly from `focusBook -> peerBook` (`type: 'similar'`, weight `1`) if matched purely by tag similarity.

### C. Live On-Demand Graph Expansion (`RelationshipsView.tsx`)

Clicking **"Expand live from LibexDB"** on any inner hub triggers a real backend proxy request:
- **Author hub** (with `entityAsin`) → `GET /api/libex/author/:asin/books`
- **Series hub** (with `entityAsin`) → `GET /api/libex/series/:asin/books`
- **Narrator hub** (by name) → `GET /api/libex/narrator/books?name=...`

Returned books are merged into `catalog` via `onMergeLiveBooks()`, which immediately triggers `useMemo(() => buildRelationshipGraph(...))` to weave the newly fetched books into the live graph.

---

## 3. How to Create Relationships (Automatic & Manual Options)

### Option 1: Automatic Relationships (Zero Code Changes)

Because matching is metadata-driven, any audiobook added to `src/data/seedCatalog.json` or fetched from `/api/libex/*` automatically forms relationships whenever its normalized fields share values (case-insensitive) with existing books:

```json
{
  "asin": "B0EXAMPLE01",
  "title": "Example Sequel",
  "authors": [{ "asin": "B0AUTHOR01", "name": "Matt Dinniman" }],
  "narrators": [{ "name": "Jeff Hays" }],
  "series": [{ "asin": "B0SERIES01", "name": "Dungeon Crawler Carl", "position": "4" }],
  "genres": [{ "asin": null, "name": "Fantasy", "betterType": "genre" }]
}
```

- Matching `series[].name` → links into the **Series** hub & adds `+45` similarity.
- Matching `authors[].name` → links into the **Author** hub & adds `+30` similarity.
- Matching `narrators[].name` → links into the **Narrator** hub & adds `+24` similarity.
- Matching `genres[].name` → links into **Genre** hubs & contributes to Jaccard similarity.

### Option 2: Adding Manual / Editorial Curated Relationships

If you want to support **manual relationships** that metadata alone cannot infer (for example: `"inspired_by"`, `"spin_off"`, `"same_shared_universe"`, or `"editorial_companion"`), you can extend the graph engine in 3 small steps:

1. **Add a custom edge type** in `src/types/audiobook.ts`:
   ```ts
   export type GraphEdgeType = 'author' | 'series' | 'narrator' | 'genre' | 'similar' | 'manual';

   export interface ManualRelation {
     sourceAsin: string;
     targetAsin: string;
     label: string; // e.g. "Spin-off", "Inspired by", "Shared Cosmere lore"
   }
   ```
2. **Pass `manualRelations: ManualRelation[]`** into `buildRelationshipGraph()` in `src/utils/graph.ts`:
   - Filter relations where `sourceAsin === focusBook.asin` or `targetAsin === focusBook.asin`.
   - Ensure the peer book is added to `selectedPeers` (even if it shares no author/series/narrator).
   - Emit a direct `GraphEdge` with `type: 'manual'`, `label: rel.label`, and `weight: 2.2`.
3. **Add a layer toggle & editor UI** in `src/views/RelationshipsView.tsx`:
   - Add `{ id: 'manual', label: 'Curated Links', stroke: '#34D399' }` to `EDGE_TYPES`.
   - Persist user-created `ManualRelation[]` in `localStorage` (or a database table) alongside `UserCollection[]`.

---

## 4. Unit Test Coverage

The similarity and graph logic is pure and unit-tested in `src/utils/graph.test.ts`:
- `computeBookSimilarity` verifies that series + author + narrator overlap outscores genre-only overlap.
- `findSimilarBooks` verifies focus-book exclusion and descending score sorting.
- `buildRelationshipGraph` verifies node deduplication and `enabledEdges` layer filtering.

Run with:
```bash
npx --yes tsx --test src/utils/graph.test.ts
```
