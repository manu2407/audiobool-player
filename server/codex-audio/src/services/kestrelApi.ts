export interface KestrelBook {
  id: string;
  title: string;
  author: string;
  narrator?: string;
  series?: string;
  seriesPosition?: number;
  isChecked?: boolean;
  durationSec: number;
  format: string;
  fileSizeBytes: number;
  coverUrl?: string;
  addedAt: string;
}

export interface KestrelChapter {
  index: number;
  title: string;
  startSec: number;
  endSec: number;
}

export interface KestrelDownloadJob {
  id: string;
  title: string;
  author?: string;
  narrator?: string;
  source: string;
  status: string;
  progress?: number;
  progressBytes?: number;
  totalBytes?: number;
  speedBps?: number;
  downloadSpeedBps?: number;
  uploadSpeedBps?: number;
  etaSec?: number;
  peers?: number;
  addedAt?: string;
  createdAt?: string;
  errorMessage?: string | null;
  error?: string | null;
}

export function computeDownloadProgress(job: KestrelDownloadJob): number {
  if (job.status === 'imported' || job.status === 'complete') return 100;
  if (typeof job.progress === 'number') return job.progress;
  if (typeof job.totalBytes === 'number' && job.totalBytes > 0 && typeof job.progressBytes === 'number') {
    return Math.min(100, Math.max(0, (job.progressBytes / job.totalBytes) * 100));
  }
  return 0;
}

export interface KestrelHealth {
  status: string;
  engine: string;
  rssMb: number;
  maxRamMb: number;
  bookCount: number;
  wishlistCount: number;
  activeDownloads: number;
}

export interface SavedPlaybackState {
  bookId: string;
  title: string;
  author?: string;
  coverUrl?: string;
  positionSec: number;
  durationSec: number;
  rate: number;
  updatedAt: string;
}

const STORAGE_PLAYBACK_KEY = 'kestrel.client.playback';

export function readPlaybackStateMap(): Record<string, SavedPlaybackState> {
  try {
    const raw = localStorage.getItem(STORAGE_PLAYBACK_KEY);
    return raw ? JSON.parse(raw) : {};
  } catch {
    return {};
  }
}

export function savePlaybackState(book: KestrelBook, positionSec: number, rate = 1): void {
  try {
    const map = readPlaybackStateMap();
    map[book.id] = {
      bookId: book.id,
      title: book.title,
      author: book.author,
      coverUrl: book.coverUrl || `/api/v1/books/${book.id}/cover`,
      positionSec: Math.max(0, Math.round(positionSec)),
      durationSec: book.durationSec,
      rate,
      updatedAt: new Date().toISOString(),
    };
    localStorage.setItem(STORAGE_PLAYBACK_KEY, JSON.stringify(map));
  } catch {}
}

export async function fetchKestrelHealth(): Promise<KestrelHealth | null> {
  try {
    const res = await fetch('/api/v1/health');
    if (!res.ok) return null;
    return (await res.json()) as KestrelHealth;
  } catch {
    return null;
  }
}

export async function fetchKestrelBooks(): Promise<KestrelBook[]> {
  try {
    const res = await fetch('/api/v1/books');
    if (!res.ok) return [];
    const data = await res.json();
    return data.books || [];
  } catch {
    return [];
  }
}

export async function fetchKestrelChapters(bookId: string): Promise<KestrelChapter[]> {
  try {
    const res = await fetch(`/api/v1/books/${encodeURIComponent(bookId)}/chapters`);
    if (!res.ok) return [];
    const data = await res.json();
    return data.chapters || [];
  } catch {
    return [];
  }
}

export async function rescanKestrelLibrary(): Promise<{ count: number }> {
  const res = await fetch('/api/v1/books/rescan', { method: 'POST' });
  if (!res.ok) throw new Error('Rescan failed');
  return res.json();
}

export async function fetchKestrelDownloads(): Promise<KestrelDownloadJob[]> {
  try {
    const res = await fetch('/api/v1/downloads');
    if (!res.ok) return [];
    const data = await res.json();
    return data.jobs || [];
  } catch {
    return [];
  }
}

export interface SourceSearchResult {
  id: string;
  protocol?: string;
  metadata: {
    title: string;
    author?: string;
    narrator?: string;
    format?: string;
    filesize_bytes?: number;
    filesize_display?: string;
    bitrate?: string;
    language?: string;
    abridged?: boolean;
  };
  provider: {
    id: string;
    name: string;
    media_type?: string;
  };
  links: {
    source_page?: string;
    cover_url?: string;
    magnet_uri?: string;
    direct_url?: string;
  };
  availability?: {
    magnet?: boolean;
    source_page?: boolean;
  };
}

export async function searchAudiobookSources(query: string): Promise<SourceSearchResult[]> {
  const cleanQ = query.trim();
  if (!cleanQ) return [];

  // 1. Try search with provider=audiobookbay
  const q = new URLSearchParams({ q: cleanQ, provider: 'audiobookbay' });
  const res = await fetch(`/api/v1/sources/search?${q.toString()}`);
  if (!res.ok) {
    const err = await res.json().catch(() => ({ message: 'Search failed' }));
    throw new Error(err.message || 'Failed to search AudiobookBay');
  }
  const data = await res.json();
  let results: SourceSearchResult[] = data.results || [];

  // 2. If 0 results and query has subtitles/colons/dashes, try the simplified main title
  if (results.length === 0 && (cleanQ.includes(':') || cleanQ.includes('-') || cleanQ.includes('—'))) {
    const simplified = cleanQ.split(/[:–—]/)[0].trim();
    if (simplified && simplified.toLowerCase() !== cleanQ.toLowerCase()) {
      const q2 = new URLSearchParams({ q: simplified, provider: 'audiobookbay' });
      const res2 = await fetch(`/api/v1/sources/search?${q2.toString()}`);
      if (res2.ok) {
        const data2 = await res2.json();
        results = data2.results || [];
      }
    }
  }

  return results;
}

export async function acquireSourceItem(item: SourceSearchResult): Promise<void> {
  const magnet = item.links?.magnet_uri?.trim() || undefined;
  const directUrl = item.links?.direct_url?.trim() || undefined;
  const sourcePage = item.links?.source_page?.trim() || undefined;

  const res = await fetch('/api/v1/acquire', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      title: item.metadata.title,
      author: item.metadata.author || '',
      narrator: item.metadata.narrator || '',
      magnet,
      directUrl,
      sourcePage,
      coverUrl: item.links?.cover_url || undefined,
      source: item.provider?.id || 'audiobookbay',
    }),
  });

  if (!res.ok) {
    const err = await res.json().catch(() => ({ message: 'Download failed' }));
    throw new Error(err.message || 'Failed to start download');
  }
}

export async function acquireDirectMagnet(magnet: string, title?: string): Promise<void> {
  const res = await fetch('/api/v1/acquire', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({
      magnet,
      title: title || '',
      source: 'magnet',
    }),
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({ message: 'Download failed' }));
    throw new Error(err.message || 'Download failed');
  }
}

export async function pauseDownload(id: string): Promise<void> {
  await fetch(`/api/v1/downloads/${encodeURIComponent(id)}/pause`, { method: 'POST' });
}

export async function resumeDownload(id: string): Promise<void> {
  await fetch(`/api/v1/downloads/${encodeURIComponent(id)}/resume`, { method: 'POST' });
}

export async function deleteDownload(id: string): Promise<void> {
  await fetch(`/api/v1/downloads/${encodeURIComponent(id)}`, { method: 'DELETE' });
}

export interface KestrelBookUpdatePayload {
  title?: string;
  author?: string;
  narrator?: string;
  series?: string | null;
  seriesPosition?: number | null;
  description?: string;
  isChecked?: boolean;
}

export async function updateKestrelBook(
  bookId: string,
  payload: KestrelBookUpdatePayload
): Promise<KestrelBook> {
  const res = await fetch(`/api/v1/books/${encodeURIComponent(bookId)}`, {
    method: 'PATCH',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(payload),
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({ message: 'Update failed' }));
    throw new Error(err.message || 'Failed to update book');
  }
  return res.json();
}

export async function checkSeries(
  seriesName: string,
  isChecked = true
): Promise<{ series: string; updatedCount: number; isChecked: boolean }> {
  const res = await fetch(`/api/v1/series/${encodeURIComponent(seriesName)}/check`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ isChecked }),
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({ message: 'Failed to update series check state' }));
    throw new Error(err.message || 'Failed to update series check state');
  }
  return res.json();
}

export async function matchBookLibex(
  bookId: string,
  asin: string,
  region = 'us'
): Promise<KestrelBook> {
  const res = await fetch(`/api/v1/books/${encodeURIComponent(bookId)}/match-libex`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ asin, region }),
  });
  if (!res.ok) {
    const err = await res.json().catch(() => ({ message: 'Match failed' }));
    throw new Error(err.message || 'Failed to match book with LibexDB');
  }
  return res.json();
}

export interface LibexSeriesMatch {
  asin: string;
  title: string;
  author: string;
  narrator?: string;
  seriesName?: string;
  seriesPosition?: number;
  coverUrl?: string;
  rating?: number;
  summary?: string;
}

export async function searchLibexForBook(
  title: string,
  author?: string
): Promise<LibexSeriesMatch[]> {
  const cleanTitle = title
    .replace(/\s*\([^)]*\)/g, '')
    .replace(/\[[^\]]*\]/g, '')
    .split(/[:–—]/)[0]
    .trim();

  const query = author ? `${cleanTitle} ${author}` : cleanTitle;
  const res = await fetch(`/api/libex/search?q=${encodeURIComponent(query)}&limit=8`);
  if (!res.ok) return [];
  const data = await res.json();
  const rawBooks = (data.books || []) as any[];

  return rawBooks.map((b) => {
    const authorName = (b.authors || []).map((a: any) => a.name).join(', ');
    const narratorName = (b.narrators || []).map((n: any) => n.name).join(', ');
    const s = b.series && b.series.length > 0 ? b.series[0] : null;
    let sPos: number | undefined;
    if (s && s.position) {
      const parsed = parseFloat(s.position);
      if (!isNaN(parsed)) sPos = parsed;
    }

    return {
      asin: b.asin,
      title: b.title,
      author: authorName,
      narrator: narratorName,
      seriesName: s ? s.name : undefined,
      seriesPosition: sPos,
      coverUrl: b.imageUrl,
      rating: b.rating,
      summary: b.summary || b.description,
    };
  });
}

