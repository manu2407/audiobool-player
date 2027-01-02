import type { Audiobook } from '../types/audiobook';

export function formatDuration(minutes: number | null | undefined): string {
  if (!minutes || minutes <= 0) return '—';
  const hrs = Math.floor(minutes / 60);
  const mins = Math.round(minutes % 60);
  if (hrs === 0) return `${mins}m`;
  if (mins === 0) return `${hrs}h`;
  return `${hrs}h ${mins}m`;
}

export function formatHoursOnly(minutes: number): string {
  if (!minutes || minutes <= 0) return '0h';
  const hrs = minutes / 60;
  return hrs >= 100 ? `${Math.round(hrs).toLocaleString()}h` : `${hrs.toFixed(1)}h`;
}

export function formatCompactNumber(value: number | null | undefined): string {
  if (value === null || value === undefined) return '0';
  if (value >= 1_000_000) return `${(value / 1_000_000).toFixed(2)}M`;
  if (value >= 10_000) return `${(value / 1_000).toFixed(1)}k`;
  if (value >= 1_000) return `${(value / 1_000).toFixed(2)}k`;
  return value.toLocaleString();
}

export function formatReleaseYear(releaseDate: string | null | undefined): string {
  if (!releaseDate) return '—';
  const d = new Date(releaseDate);
  if (Number.isNaN(d.getTime())) return '—';
  return String(d.getUTCFullYear());
}

export function formatReleaseDate(releaseDate: string | null | undefined): string {
  if (!releaseDate) return 'Unknown';
  const d = new Date(releaseDate);
  if (Number.isNaN(d.getTime())) return 'Unknown';
  return d.toLocaleDateString('en-US', {
    year: 'numeric',
    month: 'short',
    day: 'numeric',
    timeZone: 'UTC',
  });
}

export function cleanHtmlSummary(raw: string | null | undefined): string {
  if (!raw) return 'No editorial summary indexed for this edition.';
  return raw
    .replace(/<br\s*\/?>/gi, '\n')
    .replace(/<\/p>/gi, '\n\n')
    .replace(/<[^>]+>/g, '')
    .replace(/&nbsp;/gi, ' ')
    .replace(/&amp;/gi, '&')
    .replace(/&quot;/gi, '"')
    .replace(/&#39;/gi, "'")
    .replace(/&rsquo;/gi, '’')
    .replace(/&mdash;/gi, '—')
    .replace(/\n{3,}/g, '\n\n')
    .trim();
}

export function getPrimaryGenres(book: Audiobook): string[] {
  const genres = book.genres.filter((g) => g.betterType === 'genre').map((g) => g.name);
  if (genres.length > 0) return Array.from(new Set(genres));
  return Array.from(new Set(book.genres.slice(0, 2).map((g) => g.name)));
}

export function getSecondaryTags(book: Audiobook): string[] {
  return Array.from(
    new Set(book.genres.filter((g) => g.betterType !== 'genre').map((g) => g.name))
  );
}

export function formatBookFormat(format: string | null | undefined): string {
  if (!format) return 'Unabridged';
  return format
    .split('_')
    .map((part) => part.charAt(0).toUpperCase() + part.slice(1))
    .join(' ');
}

export function formatChapterDuration(ms: number): string {
  const totalSec = Math.max(0, Math.round(ms / 1000));
  const hrs = Math.floor(totalSec / 3600);
  const mins = Math.floor((totalSec % 3600) / 60);
  const secs = totalSec % 60;
  if (hrs > 0) {
    return `${hrs}:${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
  }
  return `${mins}:${String(secs).padStart(2, '0')}`;
}
