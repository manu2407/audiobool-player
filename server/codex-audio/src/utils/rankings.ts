import type {
  Audiobook,
  DurationBucket,
  ExploreFilters,
  NarratorRankingEntry,
  RankedBookEntry,
  RankingDimension,
  SeriesRankingEntry,
} from '../types/audiobook';

export const DEFAULT_EXPLORE_FILTERS: ExploreFilters = {
  query: '',
  genres: [],
  minRating: 0,
  duration: 'all',
  narrator: '',
  language: 'all',
  region: 'all',
  whisperSyncOnly: false,
  hasPdfOnly: false,
  sortBy: 'bayesian',
};

/**
 * Bayesian weighted quality rating (IMDb / shrinkage estimator):
 *   WR = (v / (v + m)) * R + (m / (v + m)) * C
 * Ensures a title with 4.92 from 12 ratings shrinks toward the global prior C
 * rather than outranking a 4.80 title validated by 20,000+ ratings.
 */
export function computeBayesianScore(
  rating: number | null,
  numRatings: number,
  globalMean: number,
  minVotes = 1500
): number {
  if (rating === null || Number.isNaN(rating) || rating <= 0) {
    return Number(globalMean.toFixed(3));
  }
  const v = Math.max(0, numRatings);
  const m = Math.max(1, minVotes);
  const score = (v / (v + m)) * rating + (m / (v + m)) * globalMean;
  return Number(score.toFixed(3));
}

export function computeCatalogMeanRating(books: Audiobook[]): number {
  const rated = books.filter((b) => typeof b.rating === 'number' && b.rating > 0);
  if (rated.length === 0) return 4.45;
  const total = rated.reduce((sum, b) => sum + (b.rating || 0), 0);
  return Number((total / rated.length).toFixed(3));
}

export function matchesDurationBucket(minutes: number | null, bucket: DurationBucket): boolean {
  if (bucket === 'all') return true;
  if (!minutes || minutes <= 0) return false;
  switch (bucket) {
    case 'short':
      return minutes < 600; // < 10h
    case 'medium':
      return minutes >= 600 && minutes < 1200; // 10-20h
    case 'long':
      return minutes >= 1200 && minutes < 2100; // 20-35h
    case 'epic':
      return minutes >= 2100; // 35h+
    default:
      return true;
  }
}

export function filterBooks(books: Audiobook[], filters: ExploreFilters): Audiobook[] {
  const q = filters.query.trim().toLowerCase();
  const narratorFilter = filters.narrator.trim().toLowerCase();
  const globalMean = computeCatalogMeanRating(books);

  const filtered = books.filter((book) => {
    if (q) {
      const haystack = [
        book.title,
        book.subtitle || '',
        book.asin,
        book.publisher || '',
        book.description,
        ...book.authors.map((a) => a.name),
        ...book.narrators.map((n) => n.name),
        ...book.series.map((s) => s.name),
        ...book.genres.map((g) => g.name),
      ]
        .join(' ')
        .toLowerCase();

      const terms = q.split(/\s+/).filter(Boolean);
      const matchesAllTerms = terms.every((term) => haystack.includes(term));
      if (!matchesAllTerms) return false;
    }

    if (filters.genres.length > 0) {
      const bookGenreNames = new Set(book.genres.map((g) => g.name.toLowerCase()));
      const hasMatch = filters.genres.some((selected) => {
        const needle = selected.toLowerCase();
        for (const gn of bookGenreNames) {
          if (gn === needle || gn.includes(needle)) return true;
        }
        return false;
      });
      if (!hasMatch) return false;
    }

    if (filters.minRating > 0 && (book.rating === null || book.rating < filters.minRating)) {
      return false;
    }

    if (!matchesDurationBucket(book.lengthMinutes, filters.duration)) {
      return false;
    }

    if (narratorFilter) {
      const hasNarrator = book.narrators.some((n) =>
        n.name.toLowerCase().includes(narratorFilter)
      );
      if (!hasNarrator) return false;
    }

    if (filters.language !== 'all' && book.language.toLowerCase() !== filters.language.toLowerCase()) {
      return false;
    }

    if (filters.region !== 'all') {
      const regs = book.regions.map((r) => r.toLowerCase());
      if (!regs.includes(filters.region.toLowerCase()) && book.region.toLowerCase() !== filters.region.toLowerCase()) {
        return false;
      }
    }

    if (filters.whisperSyncOnly && !book.whisperSync) return false;
    if (filters.hasPdfOnly && !book.hasPdf) return false;

    return true;
  });

  const sorted = [...filtered];
  sorted.sort((a, b) => {
    switch (filters.sortBy) {
      case 'bayesian': {
        const sa = computeBayesianScore(a.rating, a.numRatings, globalMean);
        const sb = computeBayesianScore(b.rating, b.numRatings, globalMean);
        return sb - sa || b.numRatings - a.numRatings;
      }
      case 'popular':
        return b.numRatings - a.numRatings || (b.rating || 0) - (a.rating || 0);
      case 'rating':
        return (b.rating || 0) - (a.rating || 0) || b.numRatings - a.numRatings;
      case 'longest':
        return (b.lengthMinutes || 0) - (a.lengthMinutes || 0);
      case 'newest': {
        const da = a.releaseDate ? Date.parse(a.releaseDate) : 0;
        const db = b.releaseDate ? Date.parse(b.releaseDate) : 0;
        return db - da;
      }
      case 'title':
        return a.title.localeCompare(b.title);
      case 'relevance':
      default: {
        if (q) {
          const aTitle = a.title.toLowerCase().includes(q) ? 1 : 0;
          const bTitle = b.title.toLowerCase().includes(q) ? 1 : 0;
          if (aTitle !== bTitle) return bTitle - aTitle;
        }
        const sa = computeBayesianScore(a.rating, a.numRatings, globalMean);
        const sb = computeBayesianScore(b.rating, b.numRatings, globalMean);
        return sb - sa || b.numRatings - a.numRatings;
      }
    }
  });

  return sorted;
}

export function rankBooks(
  books: Audiobook[],
  dimension: Exclude<RankingDimension, 'narrators' | 'series'>,
  minVotes = 1500
): RankedBookEntry[] {
  const globalMean = computeCatalogMeanRating(books);

  // Raw rating order for delta comparisons
  const rawOrder = [...books].sort(
    (a, b) => (b.rating || 0) - (a.rating || 0) || b.numRatings - a.numRatings
  );
  const rawRankMap = new Map<string, number>();
  rawOrder.forEach((b, idx) => rawRankMap.set(b.asin, idx + 1));

  const scored = books.map((book) => ({
    book,
    bayesianScore: computeBayesianScore(book.rating, book.numRatings, globalMean, minVotes),
    rawRank: rawRankMap.get(book.asin) || 0,
  }));

  scored.sort((a, b) => {
    switch (dimension) {
      case 'quality_adjusted':
        return b.bayesianScore - a.bayesianScore || b.book.numRatings - a.book.numRatings;
      case 'highest_rated':
        return (b.book.rating || 0) - (a.book.rating || 0) || b.book.numRatings - a.book.numRatings;
      case 'most_popular':
        return b.book.numRatings - a.book.numRatings || b.bayesianScore - a.bayesianScore;
      case 'most_reviewed':
        return b.book.numReviews - a.book.numReviews || b.book.numRatings - a.book.numRatings;
      case 'longest':
        return (b.book.lengthMinutes || 0) - (a.book.lengthMinutes || 0);
      case 'newest': {
        const da = a.book.releaseDate ? Date.parse(a.book.releaseDate) : 0;
        const db = b.book.releaseDate ? Date.parse(b.book.releaseDate) : 0;
        return db - da;
      }
    }
  });

  return scored.map((entry, idx) => {
    const rank = idx + 1;
    return {
      book: entry.book,
      rank,
      bayesianScore: entry.bayesianScore,
      rawRank: entry.rawRank,
      rankDelta: entry.rawRank - rank,
    };
  });
}

export function aggregateNarratorRankings(
  books: Audiobook[],
  minVotes = 1500
): NarratorRankingEntry[] {
  const globalMean = computeCatalogMeanRating(books);
  const map = new Map<string, Audiobook[]>();

  for (const book of books) {
    for (const narrator of book.narrators) {
      const list = map.get(narrator.name) || [];
      list.push(book);
      map.set(narrator.name, list);
    }
  }

  const entries: NarratorRankingEntry[] = [];
  for (const [name, list] of map.entries()) {
    const totalRatings = list.reduce((sum, b) => sum + b.numRatings, 0);
    const totalMinutes = list.reduce((sum, b) => sum + (b.lengthMinutes || 0), 0);
    const weightedNum = list.reduce(
      (sum, b) => sum + (b.rating || globalMean) * Math.max(1, b.numRatings),
      0
    );
    const weightedDen = list.reduce((sum, b) => sum + Math.max(1, b.numRatings), 0);
    const avgRating = Number((weightedNum / Math.max(1, weightedDen)).toFixed(2));
    const bayesianScore = computeBayesianScore(avgRating, totalRatings, globalMean, minVotes);

    const topBooks = [...list].sort((a, b) => b.numRatings - a.numRatings).slice(0, 4);

    entries.push({
      name,
      bookCount: list.length,
      totalRatings,
      avgRating,
      bayesianScore,
      totalMinutes,
      topBooks,
    });
  }

  return entries.sort(
    (a, b) => b.bayesianScore - a.bayesianScore || b.totalRatings - a.totalRatings
  );
}

export function aggregateSeriesRankings(
  books: Audiobook[],
  minVotes = 1500
): SeriesRankingEntry[] {
  const globalMean = computeCatalogMeanRating(books);
  const map = new Map<string, { asin: string | null; name: string; books: Audiobook[] }>();

  for (const book of books) {
    for (const ser of book.series) {
      const key = ser.asin || ser.name.toLowerCase();
      const existing = map.get(key) || { asin: ser.asin, name: ser.name, books: [] };
      if (!existing.books.some((b) => b.asin === book.asin)) {
        existing.books.push(book);
      }
      map.set(key, existing);
    }
  }

  const entries: SeriesRankingEntry[] = [];
  for (const [key, item] of map.entries()) {
    const totalRatings = item.books.reduce((sum, b) => sum + b.numRatings, 0);
    const totalMinutes = item.books.reduce((sum, b) => sum + (b.lengthMinutes || 0), 0);
    const weightedNum = item.books.reduce(
      (sum, b) => sum + (b.rating || globalMean) * Math.max(1, b.numRatings),
      0
    );
    const weightedDen = item.books.reduce((sum, b) => sum + Math.max(1, b.numRatings), 0);
    const avgRating = Number((weightedNum / Math.max(1, weightedDen)).toFixed(2));
    const bayesianScore = computeBayesianScore(avgRating, totalRatings, globalMean, minVotes);

    const sortedBooks = [...item.books].sort((a, b) => {
      const pa = Number(a.series.find((s) => s.name === item.name)?.position || 999);
      const pb = Number(b.series.find((s) => s.name === item.name)?.position || 999);
      return pa - pb;
    });

    entries.push({
      key,
      asin: item.asin,
      name: item.name,
      bookCount: sortedBooks.length,
      totalRatings,
      avgRating,
      bayesianScore,
      totalMinutes,
      books: sortedBooks,
    });
  }

  return entries.sort(
    (a, b) => b.bayesianScore - a.bayesianScore || b.totalRatings - a.totalRatings
  );
}

export function extractTopGenres(books: Audiobook[], limit = 16): Array<{ name: string; count: number }> {
  const counts = new Map<string, number>();
  for (const book of books) {
    const seen = new Set<string>();
    for (const g of book.genres) {
      if (!seen.has(g.name)) {
        seen.add(g.name);
        counts.set(g.name, (counts.get(g.name) || 0) + 1);
      }
    }
  }
  return Array.from(counts.entries())
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name))
    .slice(0, limit);
}

export function extractTopNarrators(books: Audiobook[], limit = 12): Array<{ name: string; count: number }> {
  const counts = new Map<string, number>();
  for (const book of books) {
    for (const n of book.narrators) {
      counts.set(n.name, (counts.get(n.name) || 0) + 1);
    }
  }
  return Array.from(counts.entries())
    .map(([name, count]) => ({ name, count }))
    .sort((a, b) => b.count - a.count || a.name.localeCompare(b.name))
    .slice(0, limit);
}
