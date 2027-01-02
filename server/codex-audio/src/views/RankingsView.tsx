import { useMemo, useState } from 'react';
import { motion } from 'motion/react';
import { ArrowDown, ArrowUp, GitFork, Info, Minus } from 'lucide-react';
import type { Audiobook, RankingDimension } from '../types/audiobook';
import {
  aggregateNarratorRankings,
  aggregateSeriesRankings,
  computeCatalogMeanRating,
  extractTopGenres,
  rankBooks,
} from '../utils/rankings';
import {
  formatCompactNumber,
  formatDuration,
  formatHoursOnly,
  formatReleaseYear,
} from '../utils/formatters';
import { SPRING_SNAPPY } from '../utils/motion';
import { BookCover } from '../components/BookCover';

interface RankingsViewProps {
  catalog: Audiobook[];
  selectedAsin: string | null;
  onSelectBook: (book: Audiobook) => void;
  onExplorePreset: (preset: { query?: string; genre?: string; narrator?: string }) => void;
  onOpenGraph: (book: Audiobook) => void;
}

const DIMENSIONS: Array<{
  id: RankingDimension;
  label: string;
  definition: string;
}> = [
  {
    id: 'quality_adjusted',
    label: 'Quality-Adjusted',
    definition:
      'Bayesian weighted rating WR = (v/(v+m))·R + (m/(v+m))·C. Prevents low-volume 4.9★ outliers from outranking high-consensus classics.',
  },
  {
    id: 'highest_rated',
    label: 'Highest Rated (Raw)',
    definition:
      'Unadjusted arithmetic mean star score. Useful for spotting niche standouts before applying volume shrinkage.',
  },
  {
    id: 'most_popular',
    label: 'Most Popular',
    definition: 'Ranked strictly by total rating volume indexed across LibexDB editions.',
  },
  {
    id: 'most_reviewed',
    label: 'Most Reviewed',
    definition: 'Ranked by written listener review volume rather than tap-only star ratings.',
  },
  {
    id: 'longest',
    label: 'Longest Audiobooks',
    definition: 'Ranked by unabridged runtime in hours and minutes for endurance listening.',
  },
  {
    id: 'newest',
    label: 'Newest Releases',
    definition: 'Ordered reverse-chronologically by official publication date.',
  },
  {
    id: 'narrators',
    label: 'Narrator Rankings',
    definition:
      'Aggregated voice performer leaderboard weighted by cumulative audience ratings and Bayesian mean.',
  },
  {
    id: 'series',
    label: 'Series Rankings',
    definition:
      'Multi-volume series universes ranked by combined listener consensus and total runtime.',
  },
];

const CONFIDENCE_LEVELS = [
  { m: 100, label: 'Light (m=100)' },
  { m: 500, label: 'Moderate (m=500)' },
  { m: 1500, label: 'Standard (m=1,500)' },
  { m: 5000, label: 'Strict (m=5,000)' },
];

export function RankingsView({
  catalog,
  selectedAsin,
  onSelectBook,
  onExplorePreset,
  onOpenGraph,
}: RankingsViewProps) {
  const [dimension, setDimension] = useState<RankingDimension>('quality_adjusted');
  const [genreScope, setGenreScope] = useState<string>('all');
  const [minVotes, setMinVotes] = useState<number>(1500);

  const genres = useMemo(() => extractTopGenres(catalog, 10), [catalog]);

  const scopedCatalog = useMemo(() => {
    if (genreScope === 'all') return catalog;
    return catalog.filter((b) =>
      b.genres.some((g) => g.name.toLowerCase() === genreScope.toLowerCase())
    );
  }, [catalog, genreScope]);

  const globalMean = useMemo(() => computeCatalogMeanRating(scopedCatalog), [scopedCatalog]);

  const activeMeta = DIMENSIONS.find((d) => d.id === dimension) || DIMENSIONS[0];

  const bookRankings = useMemo(() => {
    if (dimension === 'narrators' || dimension === 'series') return [];
    return rankBooks(scopedCatalog, dimension, minVotes);
  }, [scopedCatalog, dimension, minVotes]);

  const narratorRankings = useMemo(
    () => (dimension === 'narrators' ? aggregateNarratorRankings(scopedCatalog, minVotes) : []),
    [scopedCatalog, dimension, minVotes]
  );

  const seriesRankings = useMemo(
    () => (dimension === 'series' ? aggregateSeriesRankings(scopedCatalog, minVotes) : []),
    [scopedCatalog, dimension, minVotes]
  );

  const maxRatings = useMemo(
    () => Math.max(1, ...scopedCatalog.map((b) => b.numRatings)),
    [scopedCatalog]
  );

  return (
    <div className="max-w-[1460px] mx-auto px-4 sm:px-6 lg:px-8 py-5 sm:py-6 space-y-6">
      {/* Header & Dimension Switcher */}
      <div className="space-y-4">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <h1 className="font-editorial text-2xl lg:text-3xl font-semibold text-white">
              Multi-Dimensional Rankings
            </h1>
            <p className="text-xs text-[#8E9BB3] mt-1">
              Compare raw popularity against quality-adjusted consensus across books, narrators, and series.
            </p>
          </div>

          <div className="flex flex-wrap items-center gap-3">
            <div className="flex items-center gap-2 text-xs">
              <label htmlFor="ranking-genre-scope" className="text-[#7D8AA3]">
                Genre Scope:
              </label>
              <select
                id="ranking-genre-scope"
                value={genreScope}
                onChange={(e) => setGenreScope(e.target.value)}
                className="px-2.5 py-1.5 rounded-lg bg-[#111521] border border-white/[0.09] text-xs text-[#EDF0F7] focus:outline-none focus:border-[#818CF8]"
              >
                <option value="all">All Genres ({catalog.length})</option>
                {genres.map((g) => (
                  <option key={g.name} value={g.name}>
                    {g.name} ({g.count})
                  </option>
                ))}
              </select>
            </div>
          </div>
        </div>

        {/* 8 Ranking Dimension Tabs */}
        <div
          role="tablist"
          aria-label="Ranking dimensions"
          className="flex flex-wrap items-center gap-1.5 p-1 rounded-xl bg-[#0F131F] border border-white/[0.08]"
        >
          {DIMENSIONS.map((dim) => {
            const active = dimension === dim.id;
            return (
              <button
                key={dim.id}
                type="button"
                role="tab"
                aria-selected={active}
                onClick={() => setDimension(dim.id)}
                className={`relative px-3 py-1.5 rounded-lg text-xs transition-colors whitespace-nowrap shrink-0 ${
                  active
                    ? 'text-white font-medium'
                    : 'text-[#94A0B8] hover:text-white hover:bg-white/[0.05]'
                }`}
              >
                {active && (
                  <motion.span
                    layoutId="ranking-dim-pill"
                    transition={SPRING_SNAPPY}
                    className="absolute inset-0 rounded-lg bg-[#6366F1]"
                    aria-hidden="true"
                  />
                )}
                <span className="relative z-10">{dim.label}</span>
              </button>
            );
          })}
        </div>

        {/* Transparent Methodology & Bayesian Prior Control */}
        <div className="rounded-xl border border-white/[0.08] bg-[#101420] px-4 py-3.5 flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-start gap-2.5 max-w-3xl">
            <Info className="w-4 h-4 text-[#818CF8] shrink-0 mt-0.5" />
            <div className="text-xs text-[#B6C0D4] leading-relaxed">
              <span className="font-medium text-[#F3F5FA]">{activeMeta.label}:</span>{' '}
              {activeMeta.definition}
              {(dimension === 'quality_adjusted' ||
                dimension === 'narrators' ||
                dimension === 'series') && (
                <span className="font-mono text-[#8E9BB3] ml-2">
                  Prior C = {globalMean.toFixed(2)}★
                </span>
              )}
            </div>
          </div>

          {(dimension === 'quality_adjusted' ||
            dimension === 'narrators' ||
            dimension === 'series') && (
            <div className="flex flex-wrap items-center gap-1.5">
              <span className="text-[11px] text-[#7D8AA3] mr-1">Shrinkage prior:</span>
              {CONFIDENCE_LEVELS.map((lvl) => (
                <button
                  key={lvl.m}
                  type="button"
                  onClick={() => setMinVotes(lvl.m)}
                  aria-pressed={minVotes === lvl.m}
                  className={`px-2.5 py-1 rounded-md text-[11px] font-mono transition-colors whitespace-nowrap shrink-0 ${
                    minVotes === lvl.m
                      ? 'bg-[#E5A93C]/20 text-[#F5C76B] border border-[#E5A93C]/40'
                      : 'bg-white/[0.03] text-[#8E9BB3] border border-white/[0.07] hover:text-white'
                  }`}
                >
                  {lvl.label}
                </button>
              ))}
            </div>
          )}
        </div>
      </div>

      {/* Dimension View 1: Book Leaderboard Table */}
      {dimension !== 'narrators' && dimension !== 'series' && (
        <div className="rounded-xl border border-white/[0.08] bg-[#0F131F] overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-white/[0.08] bg-[#121725] text-[11px] font-medium text-[#8E9BB3]">
                  <th className="py-3 pl-4 pr-2 w-16">Rank</th>
                  <th className="py-3 px-3">Audiobook</th>
                  <th className="py-3 px-3">Narrator</th>
                  <th className="py-3 px-3 text-right">Bayesian Q</th>
                  <th className="py-3 px-3 text-right">Raw Rating</th>
                  <th className="py-3 px-3 text-right w-40">Rating Volume</th>
                  <th className="py-3 px-3 text-right">Reviews</th>
                  <th className="py-3 px-3 text-right">Runtime</th>
                  <th className="py-3 pl-3 pr-4 text-right">Year</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.05] text-xs">
                {bookRankings.map(({ book, rank, bayesianScore, rankDelta }) => {
                  const isSelected = selectedAsin === book.asin;
                  const volPct = Math.max(
                    3,
                    Math.round((Math.log10(Math.max(1, book.numRatings)) / Math.log10(maxRatings)) * 100)
                  );
                  return (
                    <tr
                      key={book.asin}
                      onClick={() => onSelectBook(book)}
                      className={`cursor-pointer transition-colors ${
                        isSelected ? 'bg-[#19223B]' : 'hover:bg-white/[0.035]'
                      }`}
                    >
                      <td className="py-2.5 pl-4 pr-2 font-mono tabular-nums">
                        <div className="flex items-center gap-2">
                          <span
                            className={`font-semibold ${
                              rank <= 3 ? 'text-[#E5A93C]' : 'text-[#CBD5E1]'
                            }`}
                          >
                            {String(rank).padStart(2, '0')}
                          </span>
                          {dimension === 'quality_adjusted' && (
                            <span
                              title="Rank shift relative to raw unadjusted rating"
                              className={`inline-flex items-center text-[10px] ${
                                rankDelta > 0
                                  ? 'text-[#34D399]'
                                  : rankDelta < 0
                                  ? 'text-[#F87171]'
                                  : 'text-[#64708A]'
                              }`}
                            >
                              {rankDelta > 0 ? (
                                <>
                                  <ArrowUp className="w-2.5 h-2.5" />
                                  {rankDelta}
                                </>
                              ) : rankDelta < 0 ? (
                                <>
                                  <ArrowDown className="w-2.5 h-2.5" />
                                  {Math.abs(rankDelta)}
                                </>
                              ) : (
                                <Minus className="w-2.5 h-2.5" />
                              )}
                            </span>
                          )}
                        </div>
                      </td>

                      <td className="py-2.5 px-3">
                        <div className="flex items-center gap-3 min-w-[240px]">
                          <BookCover
                            src={book.imageUrl}
                            title={book.title}
                            author={book.authors[0]?.name}
                            className="w-10 h-10 rounded shrink-0"
                          />
                          <div className="min-w-0">
                            <button
                              type="button"
                              onClick={(e) => {
                                e.stopPropagation();
                                onSelectBook(book);
                              }}
                              className="font-medium text-[#F3F5FA] hover:text-[#A5B4FC] text-left truncate block max-w-[300px]"
                            >
                              {book.title}
                            </button>
                            <p className="text-[11px] text-[#8E9BB3] truncate max-w-[300px]">
                              {book.authors.map((a) => a.name).join(', ')}
                              {book.series[0] ? ` · ${book.series[0].name}` : ''}
                            </p>
                          </div>
                        </div>
                      </td>

                      <td className="py-2.5 px-3 text-[#9AA6BD] max-w-[170px] truncate">
                        {book.narrators.map((n) => n.name).join(', ') || '—'}
                      </td>

                      <td className="py-2.5 px-3 text-right font-mono tabular-nums font-semibold text-[#E5A93C]">
                        {bayesianScore.toFixed(3)}
                      </td>

                      <td className="py-2.5 px-3 text-right font-mono tabular-nums text-[#EDF0F7]">
                        {book.rating ? book.rating.toFixed(2) : '—'}
                      </td>

                      <td className="py-2.5 px-3 text-right font-mono tabular-nums">
                        <div className="flex items-center justify-end gap-2">
                          <div className="w-16 h-1.5 rounded-full bg-white/[0.06] overflow-hidden">
                            <div
                              className="h-full rounded-full bg-[#6366F1]"
                              style={{ width: `${volPct}%` }}
                            />
                          </div>
                          <span className="text-[#CBD5E1] w-14 text-right">
                            {formatCompactNumber(book.numRatings)}
                          </span>
                        </div>
                      </td>

                      <td className="py-2.5 px-3 text-right font-mono tabular-nums text-[#94A0B8]">
                        {formatCompactNumber(book.numReviews)}
                      </td>

                      <td className="py-2.5 px-3 text-right font-mono tabular-nums text-[#94A0B8] whitespace-nowrap">
                        {formatDuration(book.lengthMinutes)}
                      </td>

                      <td className="py-2.5 pl-3 pr-4 text-right font-mono tabular-nums text-[#7D8AA3]">
                        {formatReleaseYear(book.releaseDate)}
                      </td>
                    </tr>
                  );
                })}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Dimension View 2: Narrator Rankings */}
      {dimension === 'narrators' && (
        <div className="rounded-xl border border-white/[0.08] bg-[#0F131F] overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-white/[0.08] bg-[#121725] text-[11px] font-medium text-[#8E9BB3]">
                  <th className="py-3 pl-4 pr-2 w-14">Rank</th>
                  <th className="py-3 px-3">Narrator</th>
                  <th className="py-3 px-3">Notable Works in Scope</th>
                  <th className="py-3 px-3 text-right">Titles</th>
                  <th className="py-3 px-3 text-right">Bayesian Q</th>
                  <th className="py-3 px-3 text-right">Weighted Mean</th>
                  <th className="py-3 px-3 text-right">Total Ratings</th>
                  <th className="py-3 pl-3 pr-4 text-right">Total Audio</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.05] text-xs">
                {narratorRankings.map((entry, idx) => (
                  <tr
                    key={entry.name}
                    onClick={() => onExplorePreset({ narrator: entry.name })}
                    className="cursor-pointer hover:bg-white/[0.035] transition-colors"
                  >
                    <td className="py-3 pl-4 pr-2 font-mono tabular-nums font-semibold text-[#E5A93C]">
                      {String(idx + 1).padStart(2, '0')}
                    </td>
                    <td className="py-3 px-3 font-medium text-[#F3F5FA]">{entry.name}</td>
                    <td className="py-3 px-3 text-[#94A0B8] max-w-[340px] truncate">
                      {entry.topBooks.map((b) => b.title).join(' · ')}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums text-[#CBD5E1]">
                      {entry.bookCount}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums font-semibold text-[#E5A93C]">
                      {entry.bayesianScore.toFixed(3)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums text-[#EDF0F7]">
                      {entry.avgRating.toFixed(2)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums text-[#CBD5E1]">
                      {formatCompactNumber(entry.totalRatings)}
                    </td>
                    <td className="py-3 pl-3 pr-4 text-right font-mono tabular-nums text-[#94A0B8]">
                      {formatHoursOnly(entry.totalMinutes)}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}

      {/* Dimension View 3: Series Rankings */}
      {dimension === 'series' && (
        <div className="rounded-xl border border-white/[0.08] bg-[#0F131F] overflow-hidden">
          <div className="overflow-x-auto">
            <table className="w-full text-left border-collapse">
              <thead>
                <tr className="border-b border-white/[0.08] bg-[#121725] text-[11px] font-medium text-[#8E9BB3]">
                  <th className="py-3 pl-4 pr-2 w-14">Rank</th>
                  <th className="py-3 px-3">Series Universe</th>
                  <th className="py-3 px-3">Indexed Volumes</th>
                  <th className="py-3 px-3 text-right">Bayesian Q</th>
                  <th className="py-3 px-3 text-right">Mean Rating</th>
                  <th className="py-3 px-3 text-right">Combined Ratings</th>
                  <th className="py-3 px-3 text-right">Total Runtime</th>
                  <th className="py-3 pl-3 pr-4 text-right">Graph</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-white/[0.05] text-xs">
                {seriesRankings.map((entry, idx) => (
                  <tr
                    key={entry.key}
                    onClick={() => entry.books[0] && onSelectBook(entry.books[0])}
                    className="cursor-pointer hover:bg-white/[0.035] transition-colors"
                  >
                    <td className="py-3 pl-4 pr-2 font-mono tabular-nums font-semibold text-[#E5A93C]">
                      {String(idx + 1).padStart(2, '0')}
                    </td>
                    <td className="py-3 px-3">
                      <p className="font-medium text-[#F3F5FA]">{entry.name}</p>
                      <p className="text-[11px] text-[#8E9BB3]">
                        {entry.books[0]?.authors.map((a) => a.name).join(', ')}
                      </p>
                    </td>
                    <td className="py-3 px-3 text-[#94A0B8] max-w-[300px] truncate">
                      {entry.bookCount} vols · {entry.books.map((b) => b.title).slice(0, 2).join(', ')}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums font-semibold text-[#E5A93C]">
                      {entry.bayesianScore.toFixed(3)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums text-[#EDF0F7]">
                      {entry.avgRating.toFixed(2)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums text-[#CBD5E1]">
                      {formatCompactNumber(entry.totalRatings)}
                    </td>
                    <td className="py-3 px-3 text-right font-mono tabular-nums text-[#94A0B8]">
                      {formatHoursOnly(entry.totalMinutes)}
                    </td>
                    <td className="py-3 pl-3 pr-4 text-right">
                      {entry.books[0] && (
                        <button
                          type="button"
                          onClick={(e) => {
                            e.stopPropagation();
                            onOpenGraph(entry.books[0]);
                          }}
                          aria-label={`Open ${entry.name} in Relationship Graph`}
                          className="inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-white/[0.05] hover:bg-[#6366F1]/25 text-[#CBD5E1] hover:text-white transition-colors"
                        >
                          <GitFork className="w-3 h-3" />
                          Map
                        </button>
                      )}
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
    </div>
  );
}
