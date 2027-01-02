# LibexDB — Audiobook Discovery Environment

A responsive desktop and mobile audiobook discovery platform powered by live metadata from [libexdb.com](https://libexdb.com). Combines a streaming-inspired browsing experience (**Discover**, **Explore**, **Genres & Moods**, **Narrators**, **Series & Universes**, **My Lists**) with power-user research workspaces (**Multi-Dimensional Rankings**, **Interactive Relationship Graph**, **Metadata Catalogue**, and **Metadata Inspector**).

> Strictly a metadata, ranking, and relationship discovery environment — zero audio playback controls.

## Documentation

- **[Relationship Engine (`docs/RELATIONSHIPS.md`)](./docs/RELATIONSHIPS.md)** — How automatic metadata relationships and similarity scoring work, radial graph geometry, live LibexDB hub expansion, and how to add manual/custom relationship links.
- **[Server & Data Pipeline (`docs/SERVER_ARCHITECTURE.md`)](./docs/SERVER_ARCHITECTURE.md)** — Express + Vite architecture, in-memory TTL caching, 3-tier search routing, all `/api/libex/*` proxy endpoints, `normalizeBook()` deduplication, and Bayesian ranking math.

## Quick Start

```bash
npm install
npm run dev       # Express API + Vite SPA on http://localhost:3000
npm run build     # Production build
npm run lint      # TypeScript type-check (tsc --noEmit)
npx --yes tsx --test src/utils/rankings.test.ts src/utils/graph.test.ts
```
