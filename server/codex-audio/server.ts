import express from 'express';
import type { Request, Response } from 'express';
import path from 'path';
import fs from 'fs';
import { fileURLToPath } from 'url';

const __filename = fileURLToPath(import.meta.url);
const __dirname = path.dirname(__filename);

const LIBEX_BASE = 'https://libexdb.com';
const PORT = Number(process.env.PORT || 3000);
const CACHE_TTL_MS = 5 * 60 * 1000;

interface CacheEntry {
  expiresAt: number;
  data: unknown;
}

const cache = new Map<string, CacheEntry>();

function getCached<T>(key: string): T | null {
  const entry = cache.get(key);
  if (!entry) return null;
  if (Date.now() > entry.expiresAt) {
    cache.delete(key);
    return null;
  }
  return entry.data as T;
}

function setCached(key: string, data: unknown): void {
  if (cache.size > 300) {
    const oldestKey = cache.keys().next().value;
    if (oldestKey) cache.delete(oldestKey);
  }
  cache.set(key, { expiresAt: Date.now() + CACHE_TTL_MS, data });
}

interface RawBook {
  asin?: string;
  title?: string;
  subtitle?: string | null;
  description?: string | null;
  summary?: string | null;
  extendedProductDescription?: string | null;
  region?: string | null;
  regions?: string[] | null;
  publisher?: string | null;
  isbn?: string | null;
  language?: string | null;
  rating?: number | null;
  numRatings?: number | null;
  numReviews?: number | null;
  bookFormat?: string | null;
  releaseDate?: string | null;
  publicationDatetime?: string | null;
  explicit?: boolean | null;
  hasPdf?: boolean | null;
  whisperSync?: boolean | null;
  isVvab?: boolean | null;
  imageUrl?: string | null;
  lengthMinutes?: number | null;
  link?: string | null;
  contentType?: string | null;
  plans?: string[] | null;
  authors?: Array<{ asin?: string | null; name?: string | null }> | null;
  narrators?: Array<{ name?: string | null }> | null;
  genres?: Array<{
    asin?: string | null;
    name?: string | null;
    type?: string | null;
    betterType?: string | null;
  }> | null;
  series?: Array<{
    asin?: string | null;
    name?: string | null;
    position?: string | null;
  }> | null;
}

function normalizeBook(b: RawBook) {
  return {
    asin: b.asin || '',
    title: b.title || 'Untitled Audiobook',
    subtitle: b.subtitle || null,
    description: b.description || '',
    summary: b.summary || b.extendedProductDescription || b.description || '',
    region: b.region || 'us',
    regions: Array.isArray(b.regions) && b.regions.length > 0 ? b.regions : [b.region || 'us'],
    publisher: b.publisher || null,
    isbn: b.isbn || null,
    language: b.language || 'english',
    rating: typeof b.rating === 'number' && !Number.isNaN(b.rating) ? Number(b.rating.toFixed(2)) : null,
    numRatings: typeof b.numRatings === 'number' ? b.numRatings : 0,
    numReviews: typeof b.numReviews === 'number' ? b.numReviews : 0,
    bookFormat: b.bookFormat || 'unabridged',
    releaseDate: b.releaseDate || b.publicationDatetime || null,
    explicit: Boolean(b.explicit),
    hasPdf: Boolean(b.hasPdf),
    whisperSync: Boolean(b.whisperSync),
    isVvab: Boolean(b.isVvab),
    imageUrl: b.imageUrl || null,
    lengthMinutes: typeof b.lengthMinutes === 'number' ? b.lengthMinutes : null,
    link: b.link || null,
    contentType: b.contentType || 'Product',
    plans: Array.isArray(b.plans) ? b.plans : [],
    authors: Array.from(
      new Map(
        (b.authors || [])
          .filter((a) => Boolean(a?.name))
          .map((a) => [(a.name as string).trim().toLowerCase(), { asin: a.asin || null, name: (a.name as string).trim() }])
      ).values()
    ),
    narrators: Array.from(
      new Map(
        (b.narrators || [])
          .filter((n) => Boolean(n?.name))
          .map((n) => [(n.name as string).trim().toLowerCase(), { name: (n.name as string).trim() }])
      ).values()
    ),
    genres: Array.from(
      new Map(
        (b.genres || [])
          .filter((g) => Boolean(g?.name))
          .map((g) => [
            (g.name as string).trim().toLowerCase(),
            {
              asin: g.asin || null,
              name: (g.name as string).trim(),
              betterType: g.betterType || (g.type === 'Genres' ? 'genre' : 'tag'),
            },
          ])
      ).values()
    ),
    series: (b.series || [])
      .filter((s) => Boolean(s?.name))
      .map((s) => ({
        asin: s.asin || null,
        name: s.name as string,
        position: s.position || null,
      })),
  };
}

async function fetchLibexJson<T>(urlPath: string, timeoutMs = 9000): Promise<T> {
  const cached = getCached<T>(urlPath);
  if (cached) return cached;

  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const res = await fetch(`${LIBEX_BASE}${urlPath}`, {
      signal: controller.signal,
      headers: {
        Accept: 'application/json',
        'User-Agent': 'LibexDB-Discovery-Studio/1.0',
      },
    });
    if (!res.ok) {
      throw new Error(`LibexDB upstream HTTP ${res.status}`);
    }
    const data = (await res.json()) as T;
    setCached(urlPath, data);
    return data;
  } finally {
    clearTimeout(timer);
  }
}

async function startServer() {
  const app = express();
  app.use(express.json());

  app.get('/api/health', (_req: Request, res: Response) => {
    res.json({ status: 'ok', upstream: LIBEX_BASE });
  });

  app.get('/api/libex/stats', async (req: Request, res: Response) => {
    try {
      const region = typeof req.query.region === 'string' && req.query.region ? `?region=${encodeURIComponent(req.query.region)}` : '';
      const stats = await fetchLibexJson(`/db/stats${region}`);
      res.json(stats);
    } catch (error) {
      res.status(502).json({
        error: 'Unable to reach LibexDB stats endpoint',
        detail: error instanceof Error ? error.message : 'Unknown error',
      });
    }
  });

  app.get('/api/libex/search', async (req: Request, res: Response) => {
    try {
      const q = typeof req.query.q === 'string' ? req.query.q.trim() : '';
      const author = typeof req.query.author === 'string' ? req.query.author.trim() : '';
      const narrator = typeof req.query.narrator === 'string' ? req.query.narrator.trim() : '';
      const series = typeof req.query.series === 'string' ? req.query.series.trim() : '';
      const genre = typeof req.query.genre === 'string' ? req.query.genre.trim() : '';
      const language = typeof req.query.language === 'string' ? req.query.language.trim() : 'english';
      const region = typeof req.query.region === 'string' ? req.query.region.trim() : 'us';
      const ratingBetterThan = typeof req.query.rating_better_than === 'string' ? req.query.rating_better_than.trim() : '';
      const longerThan = typeof req.query.longer_than === 'string' ? req.query.longer_than.trim() : '';
      const shorterThan = typeof req.query.shorter_than === 'string' ? req.query.shorter_than.trim() : '';
      const limit = Math.min(40, Math.max(1, Number(req.query.limit || 24)));

      let books: RawBook[] = [];

      if (q && !genre && !ratingBetterThan && !longerThan && !shorterThan) {
        const params = new URLSearchParams({
          keywords: q,
          region,
          limit: String(limit),
        });
        if (author) params.set('author', author);
        if (narrator) params.set('narrator', narrator);
        const raw = await fetchLibexJson<RawBook[]>(`/search?${params.toString()}`);
        books = Array.isArray(raw) ? raw : [];
      } else if ((q || author || narrator || series) && !genre) {
        const params = new URLSearchParams({ region, limit: String(limit) });
        if (q) params.set('title', q);
        if (author) params.set('author', author);
        if (narrator) params.set('narrator', narrator);
        if (series) params.set('series', series);
        if (language && language !== 'all') params.set('language', language);
        const raw = await fetchLibexJson<RawBook[]>(`/db/search/books?${params.toString()}`);
        books = Array.isArray(raw) ? raw : [];
      } else {
        const params = new URLSearchParams({
          region,
          limit: String(limit),
          content_type: 'Product',
          sort: 'releaseDate',
          order: 'desc',
        });
        if (q) params.set('title', q);
        if (author) params.set('author_name', author);
        if (series) params.set('series_name', series);
        if (genre) params.set('genre', genre);
        if (language && language !== 'all') params.set('language', language);
        if (ratingBetterThan) params.set('rating_better_than', ratingBetterThan);
        if (longerThan) params.set('longer_than', longerThan);
        if (shorterThan) params.set('shorter_than', shorterThan);
        const raw = await fetchLibexJson<RawBook[]>(`/db/book?${params.toString()}`);
        books = Array.isArray(raw) ? raw : [];
      }

      const normalized = books
        .filter((b) => b && b.asin && (b.contentType !== 'Podcast' || Boolean(b.lengthMinutes)))
        .map(normalizeBook);

      res.json({ books: normalized, source: 'libexdb' });
    } catch (error) {
      res.status(502).json({
        error: 'LibexDB search failed',
        detail: error instanceof Error ? error.message : 'Unknown error',
        books: [],
      });
    }
  });

  app.get('/api/libex/new-releases', async (req: Request, res: Response) => {
    try {
      const region = typeof req.query.region === 'string' ? req.query.region : 'us';
      const limit = Math.min(24, Math.max(1, Number(req.query.limit || 12)));
      const params = new URLSearchParams({
        region,
        days: '30',
        limit: String(limit * 2),
        language: 'english',
        content_type: 'Product',
        longer_than: '300',
        sort: 'releaseDate',
        order: 'desc',
      });
      const raw = await fetchLibexJson<RawBook[]>(`/db/new-releases?${params.toString()}`);
      const books = (Array.isArray(raw) ? raw : [])
        .filter((b) => b?.asin && b.imageUrl && (b.lengthMinutes || 0) >= 180)
        .slice(0, limit)
        .map(normalizeBook);
      res.json({ books, source: 'libexdb' });
    } catch {
      try {
        const region = typeof req.query.region === 'string' ? req.query.region : 'us';
        const raw = await fetchLibexJson<RawBook[]>(
          `/db/book?region=${encodeURIComponent(region)}&language=english&content_type=Product&longer_than=360&sort=releaseDate&order=desc&limit=12`
        );
        const books = (Array.isArray(raw) ? raw : [])
          .filter((b) => b?.asin && b.imageUrl)
          .map(normalizeBook);
        res.json({ books, source: 'libexdb' });
      } catch {
        res.json({ books: [], source: 'fallback' });
      }
    }
  });

  app.get('/api/libex/book/:asin', async (req: Request, res: Response) => {
    try {
      const asin = encodeURIComponent(req.params.asin);
      const region = typeof req.query.region === 'string' ? req.query.region : 'us';
      const raw = await fetchLibexJson<RawBook>(`/db/book/${asin}?region=${encodeURIComponent(region)}`);
      res.json({ book: normalizeBook(raw), source: 'libexdb' });
    } catch (error) {
      res.status(502).json({
        error: 'Failed to load book metadata',
        detail: error instanceof Error ? error.message : 'Unknown error',
      });
    }
  });

  app.get('/api/libex/book/:asin/chapters', async (req: Request, res: Response) => {
    try {
      const asin = encodeURIComponent(req.params.asin);
      const region = typeof req.query.region === 'string' ? req.query.region : 'us';
      const raw = await fetchLibexJson<{
        asin?: string;
        runtimeLengthMs?: number;
        chapters?: Array<{ title?: string; lengthMs?: number; startOffsetMs?: number }>;
      }>(`/db/book/${asin}/chapters?region=${encodeURIComponent(region)}`);
      res.json(raw);
    } catch (error) {
      res.status(404).json({
        chapters: [],
        error: error instanceof Error ? error.message : 'No chapter breakdown available',
      });
    }
  });

  app.get('/api/libex/author/:asin/books', async (req: Request, res: Response) => {
    try {
      const asin = encodeURIComponent(req.params.asin);
      const region = typeof req.query.region === 'string' ? req.query.region : 'us';
      const raw = await fetchLibexJson<RawBook[]>(
        `/db/author/${asin}/books?region=${encodeURIComponent(region)}&language=english&content_type=Product`
      );
      const books = (Array.isArray(raw) ? raw : []).filter((b) => b?.asin).slice(0, 24).map(normalizeBook);
      res.json({ books, source: 'libexdb' });
    } catch (error) {
      res.status(502).json({
        error: 'Failed to fetch author bibliography',
        detail: error instanceof Error ? error.message : 'Unknown error',
        books: [],
      });
    }
  });

  app.get('/api/libex/series/:asin/books', async (req: Request, res: Response) => {
    try {
      const asin = encodeURIComponent(req.params.asin);
      const region = typeof req.query.region === 'string' ? req.query.region : 'us';
      const raw = await fetchLibexJson<RawBook[]>(
        `/db/series/${asin}/books?region=${encodeURIComponent(region)}&language=english`
      );
      const books = (Array.isArray(raw) ? raw : []).filter((b) => b?.asin).slice(0, 30).map(normalizeBook);
      res.json({ books, source: 'libexdb' });
    } catch (error) {
      res.status(502).json({
        error: 'Failed to fetch series entries',
        detail: error instanceof Error ? error.message : 'Unknown error',
        books: [],
      });
    }
  });

  app.get('/api/libex/narrator/books', async (req: Request, res: Response) => {
    try {
      const name = typeof req.query.name === 'string' ? req.query.name.trim() : '';
      if (!name) {
        res.status(400).json({ error: 'Missing narrator name', books: [] });
        return;
      }
      const region = typeof req.query.region === 'string' ? req.query.region : 'us';
      const params = new URLSearchParams({
        name,
        region,
        language: 'english',
        content_type: 'Product',
        limit: '20',
      });
      const raw = await fetchLibexJson<RawBook[]>(`/db/narrator/books?${params.toString()}`);
      const books = (Array.isArray(raw) ? raw : []).filter((b) => b?.asin).map(normalizeBook);
      res.json({ books, source: 'libexdb' });
    } catch (error) {
      res.status(502).json({
        error: 'Failed to fetch narrator catalogue',
        detail: error instanceof Error ? error.message : 'Unknown error',
        books: [],
      });
    }
  });

  const isProd = process.env.NODE_ENV === 'production';
  const distPath = path.resolve(__dirname, 'dist');

  if (!isProd || !fs.existsSync(distPath)) {
    const { createServer: createViteServer } = await import('vite');
    const vite = await createViteServer({
      server: { middlewareMode: true },
      appType: 'spa',
    });
    app.use(vite.middlewares);
  } else {
    app.use(express.static(distPath));
    app.get('*', (_req: Request, res: Response) => {
      res.sendFile(path.join(distPath, 'index.html'));
    });
  }

  app.listen(PORT, '0.0.0.0', () => {
    console.log(`LibexDB Studio server listening on http://localhost:${PORT}`);
  });
}

startServer().catch((err) => {
  console.error('Failed to start server:', err);
  process.exit(1);
});
