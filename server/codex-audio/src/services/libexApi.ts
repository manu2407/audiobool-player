import type { Audiobook, ChapterItem, LibexStats } from '../types/audiobook';

export async function fetchLibexStats(): Promise<LibexStats | null> {
  try {
    const res = await fetch('/api/libex/stats');
    if (!res.ok) return null;
    return (await res.json()) as LibexStats;
  } catch {
    return null;
  }
}

export interface LiveSearchParams {
  q?: string;
  author?: string;
  narrator?: string;
  series?: string;
  genre?: string;
  language?: string;
  region?: string;
  ratingBetterThan?: number;
  longerThan?: number;
  shorterThan?: number;
  limit?: number;
}

export async function searchLibexLive(params: LiveSearchParams): Promise<Audiobook[]> {
  const sp = new URLSearchParams();
  if (params.q) sp.set('q', params.q);
  if (params.author) sp.set('author', params.author);
  if (params.narrator) sp.set('narrator', params.narrator);
  if (params.series) sp.set('series', params.series);
  if (params.genre) sp.set('genre', params.genre);
  if (params.language && params.language !== 'all') sp.set('language', params.language);
  if (params.region && params.region !== 'all') sp.set('region', params.region);
  if (params.ratingBetterThan && params.ratingBetterThan > 0) {
    sp.set('rating_better_than', String(params.ratingBetterThan));
  }
  if (params.longerThan) sp.set('longer_than', String(params.longerThan));
  if (params.shorterThan) sp.set('shorter_than', String(params.shorterThan));
  sp.set('limit', String(params.limit || 24));

  const res = await fetch(`/api/libex/search?${sp.toString()}`);
  if (!res.ok) {
    throw new Error(`Search failed (${res.status})`);
  }
  const data = (await res.json()) as { books?: Audiobook[] };
  return data.books || [];
}

export async function fetchLibexNewReleases(region = 'us', limit = 12): Promise<Audiobook[]> {
  try {
    const res = await fetch(
      `/api/libex/new-releases?region=${encodeURIComponent(region)}&limit=${limit}`
    );
    if (!res.ok) return [];
    const data = (await res.json()) as { books?: Audiobook[] };
    return data.books || [];
  } catch {
    return [];
  }
}

export async function fetchLibexBookByRegion(
  asin: string,
  region: string
): Promise<Audiobook | null> {
  try {
    const res = await fetch(
      `/api/libex/book/${encodeURIComponent(asin)}?region=${encodeURIComponent(region)}`
    );
    if (!res.ok) return null;
    const data = (await res.json()) as { book?: Audiobook };
    return data.book || null;
  } catch {
    return null;
  }
}

export async function fetchLibexChapters(
  asin: string,
  region = 'us'
): Promise<{ runtimeLengthMs?: number; chapters: ChapterItem[] }> {
  try {
    const res = await fetch(
      `/api/libex/book/${encodeURIComponent(asin)}/chapters?region=${encodeURIComponent(region)}`
    );
    if (!res.ok) return { chapters: [] };
    const data = (await res.json()) as {
      runtimeLengthMs?: number;
      chapters?: ChapterItem[];
    };
    return {
      runtimeLengthMs: data.runtimeLengthMs,
      chapters: Array.isArray(data.chapters) ? data.chapters : [],
    };
  } catch {
    return { chapters: [] };
  }
}

export async function fetchLibexAuthorBooks(authorAsin: string, region = 'us'): Promise<Audiobook[]> {
  const res = await fetch(
    `/api/libex/author/${encodeURIComponent(authorAsin)}/books?region=${encodeURIComponent(region)}`
  );
  if (!res.ok) return [];
  const data = (await res.json()) as { books?: Audiobook[] };
  return data.books || [];
}

export async function fetchLibexSeriesBooks(seriesAsin: string, region = 'us'): Promise<Audiobook[]> {
  const res = await fetch(
    `/api/libex/series/${encodeURIComponent(seriesAsin)}/books?region=${encodeURIComponent(region)}`
  );
  if (!res.ok) return [];
  const data = (await res.json()) as { books?: Audiobook[] };
  return data.books || [];
}

export async function fetchLibexNarratorBooks(narratorName: string, region = 'us'): Promise<Audiobook[]> {
  const res = await fetch(
    `/api/libex/narrator/books?name=${encodeURIComponent(narratorName)}&region=${encodeURIComponent(region)}`
  );
  if (!res.ok) return [];
  const data = (await res.json()) as { books?: Audiobook[] };
  return data.books || [];
}
