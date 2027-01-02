import { useEffect, useMemo, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  ArrowLeft,
  Compass,
  GitFork,
  Globe,
  Grid2x2,
  Layers,
  List,
  Loader2,
  Mic,
  RotateCcw,
  Search,
  SlidersHorizontal,
  Star,
  X,
} from 'lucide-react';
import type {
  Audiobook,
  DurationBucket,
  ExploreFilters,
  ExploreSortOption,
} from '../types/audiobook';
import { EXPLORE_MOODS } from '../data/editorialContent';
import {
  aggregateNarratorRankings,
  aggregateSeriesRankings,
  computeBayesianScore,
  computeCatalogMeanRating,
  DEFAULT_EXPLORE_FILTERS,
  extractTopGenres,
  filterBooks,
} from '../utils/rankings';
import {
  fetchLibexNarratorBooks,
  fetchLibexSeriesBooks,
  searchLibexLive,
} from '../services/libexApi';
import { formatCompactNumber, formatDuration, formatHoursOnly } from '../utils/formatters';
import { POPOVER_ENTER, POPOVER_EXIT, SPRING_SNAPPY } from '../utils/motion';
import { StreamingCard } from '../components/StreamingCard';
import { BookCard } from '../components/BookCard';
import { BookCover } from '../components/BookCover';

export type ExploreHubTab = 'browse' | 'moods' | 'narrators' | 'series';

interface ExploreViewProps {
  catalog: Audiobook[];
  filters: ExploreFilters;
  initialHubTab?: ExploreHubTab;
  initialMoodId?: string | null;
  initialNarratorName?: string | null;
  initialSeriesName?: string | null;
  selectedAsin: string | null;
  savedAsins: Set<string>;
  onChangeFilters: (next: ExploreFilters) => void;
  onOpenPreview: (book: Audiobook) => void;
  onSelectInspector: (book: Audiobook) => void;
  onToggleSave: (book: Audiobook) => void;
  onOpenGraph: (book: Audiobook) => void;
  onMergeLiveBooks: (books: Audiobook[]) => void;
  onRecordQuery: (label: string, query: string, genre?: string) => void;
}

const QUICK_CATEGORIES = [
  { id: 'all', label: 'All Titles' },
  { id: 'Fantasy', label: 'Fantasy' },
  { id: 'Science Fiction', label: 'Sci-Fi' },
  { id: 'Epic', label: 'Epic Sagas' },
  { id: 'Action & Adventure', label: 'Action & Adventure' },
  { id: 'Literature & Fiction', label: 'Fiction' },
  { id: 'Mystery, Thriller & Suspense', label: 'Mystery & Thriller' },
  { id: 'Comedy & Humor', label: 'Comedy & Wit' },
];

const LENGTH_CHOICES: Array<{ id: DurationBucket; label: string }> = [
  { id: 'all', label: 'Any length' },
  { id: 'short', label: 'Under 10h' },
  { id: 'medium', label: '10 – 20h' },
  { id: 'long', label: '20 – 35h' },
  { id: 'epic', label: '35h+ Epics' },
];

const SORT_CHOICES: Array<{ id: ExploreSortOption; label: string }> = [
  { id: 'bayesian', label: 'Recommended' },
  { id: 'popular', label: 'Most Popular' },
  { id: 'rating', label: 'Highest Rated' },
  { id: 'longest', label: 'Longest First' },
  { id: 'newest', label: 'Newest Releases' },
  { id: 'title', label: 'A – Z' },
];

export function ExploreView({
  catalog,
  filters,
  initialHubTab = 'browse',
  initialMoodId = null,
  initialNarratorName = null,
  initialSeriesName = null,
  selectedAsin,
  savedAsins,
  onChangeFilters,
  onOpenPreview,
  onSelectInspector,
  onToggleSave,
  onOpenGraph,
  onMergeLiveBooks,
  onRecordQuery,
}: ExploreViewProps) {
  const [hubTab, setHubTab] = useState<ExploreHubTab>(initialHubTab);
  const [activeMoodId, setActiveMoodId] = useState<string | null>(initialMoodId);
  const [activeNarrator, setActiveNarrator] = useState<string | null>(initialNarratorName);
  const [activeSeries, setActiveSeries] = useState<string | null>(initialSeriesName);

  const [layoutMode, setLayoutMode] = useState<'grid' | 'list'>('grid');
  const [moreFiltersOpen, setMoreFiltersOpen] = useState(false);

  const [liveLoading, setLiveLoading] = useState(false);
  const [liveNotice, setLiveNotice] = useState<string | null>(null);
  const [liveError, setLiveError] = useState<string | null>(null);
  const [hubFetchLoading, setHubFetchLoading] = useState(false);

  useEffect(() => {
    setHubTab(initialHubTab);
    setActiveMoodId(initialMoodId);
    setActiveNarrator(initialNarratorName);
    setActiveSeries(initialSeriesName);
  }, [initialHubTab, initialMoodId, initialNarratorName, initialSeriesName]);

  const globalMean = useMemo(() => computeCatalogMeanRating(catalog), [catalog]);
  const topGenres = useMemo(() => extractTopGenres(catalog, 14), [catalog]);
  const browseResults = useMemo(() => filterBooks(catalog, filters), [catalog, filters]);

  const narratorList = useMemo(() => aggregateNarratorRankings(catalog, 1500), [catalog]);
  const seriesList = useMemo(() => aggregateSeriesRankings(catalog, 1500), [catalog]);

  const activeMoodObj = useMemo(
    () => (activeMoodId ? EXPLORE_MOODS.find((m) => m.id === activeMoodId) || null : null),
    [activeMoodId]
  );

  const activeMoodBooks = useMemo(() => {
    if (!activeMoodObj) return [];
    return catalog.filter(activeMoodObj.match);
  }, [activeMoodObj, catalog]);

  const activeNarratorObj = useMemo(() => {
    if (!activeNarrator) return null;
    return (
      narratorList.find((n) => n.name.toLowerCase() === activeNarrator.toLowerCase()) || {
        name: activeNarrator,
        bookCount: 0,
        totalRatings: 0,
        avgRating: 0,
        bayesianScore: 0,
        totalMinutes: 0,
        topBooks: catalog.filter((b) =>
          b.narrators.some((n) => n.name.toLowerCase() === activeNarrator.toLowerCase())
        ),
      }
    );
  }, [activeNarrator, narratorList, catalog]);

  const activeNarratorBooks = useMemo(() => {
    if (!activeNarrator) return [];
    return catalog
      .filter((b) =>
        b.narrators.some((n) => n.name.toLowerCase() === activeNarrator.toLowerCase())
      )
      .sort((a, b) => b.numRatings - a.numRatings);
  }, [activeNarrator, catalog]);

  const activeSeriesObj = useMemo(() => {
    if (!activeSeries) return null;
    return seriesList.find((s) => s.name.toLowerCase() === activeSeries.toLowerCase()) || null;
  }, [activeSeries, seriesList]);

  const hasActiveFilters =
    Boolean(filters.query.trim()) ||
    filters.genres.length > 0 ||
    filters.minRating > 0 ||
    filters.duration !== 'all' ||
    Boolean(filters.narrator.trim()) ||
    filters.region !== 'all' ||
    filters.whisperSyncOnly ||
    filters.hasPdfOnly;

  async function handleLiveSearch(e?: React.FormEvent) {
    if (e) e.preventDefault();
    setLiveLoading(true);
    setLiveError(null);
    setLiveNotice(null);
    try {
      const books = await searchLibexLive({
        q: filters.query.trim() || undefined,
        narrator: filters.narrator.trim() || undefined,
        genre: filters.genres[0] || undefined,
        region: filters.region === 'all' ? 'us' : filters.region,
        ratingBetterThan: filters.minRating || undefined,
        limit: 24,
      });
      if (books.length > 0) {
        onMergeLiveBooks(books);
        setLiveNotice(`Found ${books.length} live audiobooks from the LibexDB library.`);
        if (filters.query.trim() || filters.genres[0]) {
          onRecordQuery(
            filters.query.trim() || filters.genres[0] || 'Explore Search',
            filters.query.trim(),
            filters.genres[0]
          );
        }
      } else {
        setLiveNotice('No additional titles matched that search in the global library.');
      }
    } catch (err) {
      setLiveError(err instanceof Error ? err.message : 'Unable to search live library.');
    } finally {
      setLiveLoading(false);
    }
  }

  async function handleLoadMoreNarrator(name: string) {
    setHubFetchLoading(true);
    setLiveNotice(null);
    try {
      const books = await fetchLibexNarratorBooks(name);
      if (books.length > 0) {
        onMergeLiveBooks(books);
        setLiveNotice(`Loaded ${books.length} audiobooks narrated by ${name}.`);
      } else {
        setLiveNotice(`All available indexed books by ${name} are already displayed.`);
      }
    } catch {
      setLiveError(`Could not load additional titles for ${name}.`);
    } finally {
      setHubFetchLoading(false);
    }
  }

  async function handleLoadCompleteSeries(seriesAsin: string | null, seriesName: string) {
    setHubFetchLoading(true);
    setLiveNotice(null);
    try {
      const books = seriesAsin
        ? await fetchLibexSeriesBooks(seriesAsin)
        : await searchLibexLive({ series: seriesName, limit: 20 });
      if (books.length > 0) {
        onMergeLiveBooks(books);
        setLiveNotice(`Synced ${books.length} volumes in ${seriesName} from LibexDB.`);
      } else {
        setLiveNotice(`No additional volumes indexed for ${seriesName}.`);
      }
    } catch {
      setLiveError(`Could not fetch additional volumes for ${seriesName}.`);
    } finally {
      setHubFetchLoading(false);
    }
  }

  const activeCategoryId = filters.genres.length === 1 ? filters.genres[0] : 'all';

  return (
    <div className="max-w-[1480px] mx-auto px-4 sm:px-6 lg:px-10 py-5 sm:py-7 space-y-6 sm:space-y-7">
      {/* Friendly Streaming Header & Hub Switcher */}
      <div className="space-y-5">
        <div className="flex flex-wrap items-end justify-between gap-4">
          <div>
            <h1 className="font-editorial text-3xl sm:text-4xl font-semibold text-white tracking-tight">
              Explore Stories
            </h1>
            <p className="text-sm text-[#8E9BB3] mt-1">
              Browse by mood, discover iconic narrators, or dive into complete multi-book worlds.
            </p>
          </div>

          {/* 4 Streaming Explore Sub-Page Tabs */}
          <div
            role="tablist"
            aria-label="Explore sections"
            className="flex flex-wrap items-center gap-1.5 p-1 rounded-xl bg-[#101420] border border-white/[0.08]"
          >
            {(
              [
                ['browse', 'Browse Titles', Compass],
                ['moods', 'Genres & Moods', Layers],
                ['narrators', 'Narrators', Mic],
                ['series', 'Series & Universes', Grid2x2],
              ] as const
            ).map(([tabId, label, Icon]) => {
              const active = hubTab === tabId;
              return (
                <button
                  key={tabId}
                  type="button"
                  role="tab"
                  aria-selected={active}
                  onClick={() => {
                    setHubTab(tabId);
                    setActiveMoodId(null);
                    setActiveNarrator(null);
                    setActiveSeries(null);
                  }}
                  className={`relative inline-flex items-center gap-2 px-3.5 py-2 rounded-lg text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                    active
                      ? 'text-[#090C12]'
                      : 'text-[#9AA6BD] hover:text-white hover:bg-white/[0.06]'
                  }`}
                >
                  {active && (
                    <motion.span
                      layoutId="explore-hub-pill"
                      transition={SPRING_SNAPPY}
                      className="absolute inset-0 rounded-lg bg-white"
                      aria-hidden="true"
                    />
                  )}
                  <span className="relative z-10 inline-flex items-center gap-2">
                    <Icon className="w-3.5 h-3.5" />
                    {label}
                  </span>
                </button>
              );
            })}
          </div>
        </div>

        {/* Clean Global Explore Search Bar (Shown on Browse tab) */}
        {hubTab === 'browse' && (
          <div className="space-y-4">
            <form onSubmit={handleLiveSearch} className="flex flex-col sm:flex-row sm:items-center gap-2.5 sm:gap-3">
              <div className="relative flex-1 min-w-0">
                <Search className="w-4 h-4 text-[#8E9BB3] absolute left-4 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={filters.query}
                  onChange={(e) => onChangeFilters({ ...filters, query: e.target.value })}
                  placeholder="Search stories, worlds, authors, or narrators..."
                  aria-label="Search audiobooks in Explore workspace"
                  className="w-full pl-11 pr-10 py-3 rounded-xl bg-[#111521] border border-white/[0.1] text-sm text-white placeholder-[#73809A] focus:outline-none focus:border-[#E5A93C]"
                />
                {filters.query && (
                  <button
                    type="button"
                    onClick={() => onChangeFilters({ ...filters, query: '' })}
                    aria-label="Clear search query"
                    className="absolute right-3 top-1/2 -translate-y-1/2 p-1 text-[#8E9BB3] hover:text-white"
                  >
                    <X className="w-4 h-4" />
                  </button>
                )}
              </div>

              <button
                type="submit"
                disabled={liveLoading}
                className="inline-flex items-center justify-center gap-2 px-5 py-3 rounded-xl bg-[#E5A93C] hover:bg-[#EEB64E] disabled:opacity-60 text-[#090C12] text-xs font-semibold transition-colors whitespace-nowrap shrink-0 w-full sm:w-auto"
              >
                {liveLoading ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <Globe className="w-4 h-4" />
                )}
                Search Full Library
              </button>
            </form>

            {/* Friendly Genre / Category Filter Buttons */}
            <div className="flex flex-wrap items-center gap-2">
              {QUICK_CATEGORIES.map((cat) => {
                const active =
                  cat.id === 'all' ? filters.genres.length === 0 : activeCategoryId === cat.id;
                return (
                  <button
                    key={cat.id}
                    type="button"
                    onClick={() =>
                      onChangeFilters({
                        ...filters,
                        genres: cat.id === 'all' ? [] : [cat.id],
                      })
                    }
                    aria-pressed={active}
                    className={`px-3.5 py-1.5 rounded-full text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                      active
                        ? 'bg-white text-[#090C12]'
                        : 'bg-[#121725] border border-white/[0.08] text-[#B6C0D4] hover:text-white hover:border-white/[0.2]'
                    }`}
                  >
                    {cat.label}
                  </button>
                );
              })}
            </div>

            {/* Calm Single-Row Filter & Sort Controls + Progressive Disclosure Power Filters */}
            <div className="flex flex-wrap items-center justify-between gap-3 pt-1 border-b border-white/[0.07] pb-4">
              <div className="flex flex-wrap items-center gap-2.5">
                <select
                  aria-label="Filter by length"
                  value={filters.duration}
                  onChange={(e) =>
                    onChangeFilters({ ...filters, duration: e.target.value as DurationBucket })
                  }
                  className="px-3 py-1.5 rounded-lg bg-[#111521] border border-white/[0.09] text-xs text-[#EDF0F7] focus:outline-none focus:border-[#E5A93C]"
                >
                  {LENGTH_CHOICES.map((opt) => (
                    <option key={opt.id} value={opt.id}>
                      {opt.label}
                    </option>
                  ))}
                </select>

                <select
                  aria-label="Filter by rating"
                  value={String(filters.minRating)}
                  onChange={(e) =>
                    onChangeFilters({ ...filters, minRating: Number(e.target.value) })
                  }
                  className="px-3 py-1.5 rounded-lg bg-[#111521] border border-white/[0.09] text-xs text-[#EDF0F7] focus:outline-none focus:border-[#E5A93C]"
                >
                  <option value="0">Any rating</option>
                  <option value="4">4.0+ stars</option>
                  <option value="4.5">4.5+ stars</option>
                  <option value="4.7">4.7+ stars</option>
                </select>

                <button
                  type="button"
                  onClick={() => setMoreFiltersOpen((prev) => !prev)}
                  aria-expanded={moreFiltersOpen}
                  className={`inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                    moreFiltersOpen
                      ? 'bg-[#6366F1]/20 border-[#6366F1]/50 text-[#E0E7FF]'
                      : 'bg-[#111521] border-white/[0.09] text-[#CBD5E1] hover:text-white'
                  }`}
                >
                  <SlidersHorizontal className="w-3.5 h-3.5" />
                  More Filters
                </button>

                {hasActiveFilters && (
                  <button
                    type="button"
                    onClick={() => onChangeFilters(DEFAULT_EXPLORE_FILTERS)}
                    className="inline-flex items-center gap-1 text-xs text-[#E5A93C] hover:text-[#F5C76B] px-2 py-1"
                  >
                    <RotateCcw className="w-3 h-3" />
                    Reset
                  </button>
                )}
              </div>

              <div className="flex items-center gap-3">
                <span className="text-xs text-[#8E9BB3] font-mono tabular-nums">
                  {browseResults.length} titles
                </span>

                <select
                  aria-label="Sort titles"
                  value={filters.sortBy}
                  onChange={(e) =>
                    onChangeFilters({ ...filters, sortBy: e.target.value as ExploreSortOption })
                  }
                  className="px-3 py-1.5 rounded-lg bg-[#111521] border border-white/[0.09] text-xs text-[#EDF0F7] focus:outline-none focus:border-[#E5A93C]"
                >
                  {SORT_CHOICES.map((opt) => (
                    <option key={opt.id} value={opt.id}>
                      Sort: {opt.label}
                    </option>
                  ))}
                </select>

                <div className="flex items-center p-0.5 rounded-lg bg-[#111521] border border-white/[0.08]">
                  <button
                    type="button"
                    onClick={() => setLayoutMode('grid')}
                    aria-label="Poster grid view"
                    aria-pressed={layoutMode === 'grid'}
                    className={`p-1.5 rounded-md transition-colors ${
                      layoutMode === 'grid'
                        ? 'bg-white/[0.14] text-white'
                        : 'text-[#7D8AA3] hover:text-white'
                    }`}
                  >
                    <Grid2x2 className="w-3.5 h-3.5" />
                  </button>
                  <button
                    type="button"
                    onClick={() => setLayoutMode('list')}
                    aria-label="Detailed list view"
                    aria-pressed={layoutMode === 'list'}
                    className={`p-1.5 rounded-md transition-colors ${
                      layoutMode === 'list'
                        ? 'bg-white/[0.14] text-white'
                        : 'text-[#7D8AA3] hover:text-white'
                    }`}
                  >
                    <List className="w-3.5 h-3.5" />
                  </button>
                </div>
              </div>
            </div>

            {/* Progressive-Disclosure Advanced Filter Drawer (Hidden by default for simplicity) */}
            <AnimatePresence>
              {moreFiltersOpen && (
                <motion.div
                  key="more-filters-drawer"
                  initial={{ opacity: 0, y: -6 }}
                  animate={{ opacity: 1, y: 0, transition: POPOVER_ENTER }}
                  exit={{ opacity: 0, y: -3, transition: POPOVER_EXIT }}
                  className="rounded-xl border border-white/[0.09] bg-[#0F1421] p-4 grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4"
                >
                  <div className="space-y-1.5">
                    <label htmlFor="adv-narrator" className="block text-xs font-medium text-[#CBD5E1]">
                      Narrator Voice
                    </label>
                    <input
                      id="adv-narrator"
                      type="text"
                      value={filters.narrator}
                      onChange={(e) => onChangeFilters({ ...filters, narrator: e.target.value })}
                      placeholder="e.g. Jeff Hays, Ray Porter..."
                      className="w-full px-3 py-1.5 rounded-lg bg-[#0A0E17] border border-white/[0.09] text-xs text-white placeholder-[#64708A] focus:outline-none focus:border-[#818CF8]"
                    />
                  </div>

                  <div className="space-y-1.5">
                    <label htmlFor="adv-subgenre" className="block text-xs font-medium text-[#CBD5E1]">
                      Specific Sub-Genre
                    </label>
                    <select
                      id="adv-subgenre"
                      value={filters.genres[0] || ''}
                      onChange={(e) =>
                        onChangeFilters({
                          ...filters,
                          genres: e.target.value ? [e.target.value] : [],
                        })
                      }
                      className="w-full px-3 py-1.5 rounded-lg bg-[#0A0E17] border border-white/[0.09] text-xs text-white focus:outline-none focus:border-[#818CF8]"
                    >
                      <option value="">All genres</option>
                      {topGenres.map((g) => (
                        <option key={g.name} value={g.name}>
                          {g.name} ({g.count})
                        </option>
                      ))}
                    </select>
                  </div>

                  <div className="space-y-1.5">
                    <label htmlFor="adv-region" className="block text-xs font-medium text-[#CBD5E1]">
                      Edition Region
                    </label>
                    <select
                      id="adv-region"
                      value={filters.region}
                      onChange={(e) => onChangeFilters({ ...filters, region: e.target.value })}
                      className="w-full px-3 py-1.5 rounded-lg bg-[#0A0E17] border border-white/[0.09] text-xs text-white focus:outline-none focus:border-[#818CF8]"
                    >
                      <option value="all">All regions</option>
                      <option value="us">United States (US)</option>
                      <option value="uk">United Kingdom (UK)</option>
                      <option value="ca">Canada (CA)</option>
                      <option value="au">Australia (AU)</option>
                    </select>
                  </div>

                  <div className="space-y-2 flex flex-col justify-center">
                    <label className="flex items-center gap-2 text-xs text-[#CBD5E1] cursor-pointer">
                      <input
                        type="checkbox"
                        checked={filters.whisperSyncOnly}
                        onChange={(e) =>
                          onChangeFilters({ ...filters, whisperSyncOnly: e.target.checked })
                        }
                        className="accent-[#E5A93C]"
                      />
                      Whispersync enabled
                    </label>
                    <label className="flex items-center gap-2 text-xs text-[#CBD5E1] cursor-pointer">
                      <input
                        type="checkbox"
                        checked={filters.hasPdfOnly}
                        onChange={(e) =>
                          onChangeFilters({ ...filters, hasPdfOnly: e.target.checked })
                        }
                        className="accent-[#E5A93C]"
                      />
                      Includes companion PDF
                    </label>
                  </div>
                </motion.div>
              )}
            </AnimatePresence>
          </div>
        )}

        {/* Live Notice / Error Feedback */}
        <AnimatePresence>
          {liveNotice && (
            <motion.div
              key="explore-live-notice"
              initial={{ opacity: 0, y: -4 }}
              animate={{ opacity: 1, y: 0, transition: POPOVER_ENTER }}
              exit={{ opacity: 0, y: -2, transition: POPOVER_EXIT }}
              className="flex items-center justify-between gap-3 px-4 py-2.5 rounded-xl bg-[#141A2C] border border-white/[0.1] text-xs text-[#E2E8F0]"
            >
              <span>{liveNotice}</span>
              <button
                type="button"
                onClick={() => setLiveNotice(null)}
                aria-label="Dismiss notice"
                className="text-[#8E9BB3] hover:text-white"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            </motion.div>
          )}
        </AnimatePresence>
        {liveError && (
          <div className="px-4 py-2.5 rounded-xl bg-[#2A1419] border border-[#DC2626]/35 text-xs text-[#FCA5A5]">
            {liveError}
          </div>
        )}
      </div>

      {/* HUB 1: BROWSE TITLES */}
      {hubTab === 'browse' && (
        <>
          {liveLoading ? (
            <div className="grid grid-cols-2 sm:grid-cols-[repeat(auto-fill,minmax(184px,1fr))] gap-3.5 sm:gap-5">
              {Array.from({ length: 10 }).map((_, idx) => (
                <div key={idx} className="space-y-2.5 animate-pulse">
                  <div className="aspect-square rounded-xl bg-white/[0.06]" />
                  <div className="h-3.5 w-3/4 rounded bg-white/[0.06]" />
                  <div className="h-3 w-1/2 rounded bg-white/[0.04]" />
                </div>
              ))}
            </div>
          ) : browseResults.length === 0 ? (
            <div className="rounded-2xl border border-white/[0.08] bg-[#101420] px-6 py-16 text-center space-y-4">
              <h2 className="font-editorial text-xl font-semibold text-white">
                No matching audiobooks in your current shelf
              </h2>
              <p className="text-sm text-[#8E9BB3] max-w-md mx-auto">
                Search the full LibexDB library to pull live results, or clear your filters to browse everything.
              </p>
              <div className="flex items-center justify-center gap-3 pt-1">
                <button
                  type="button"
                  onClick={() => handleLiveSearch()}
                  className="px-5 py-2.5 rounded-lg bg-[#E5A93C] hover:bg-[#EEB64E] text-[#090C12] text-xs font-semibold"
                >
                  Search Full Library
                </button>
                <button
                  type="button"
                  onClick={() => onChangeFilters(DEFAULT_EXPLORE_FILTERS)}
                  className="px-5 py-2.5 rounded-lg border border-white/[0.14] text-white hover:bg-white/[0.07] text-xs font-medium"
                >
                  Clear Filters
                </button>
              </div>
            </div>
          ) : layoutMode === 'grid' ? (
            <div className="grid grid-cols-2 sm:grid-cols-[repeat(auto-fill,minmax(184px,1fr))] gap-3.5 sm:gap-5 pb-6">
              {browseResults.map((book) => (
                <StreamingCard
                  key={book.asin}
                  book={book}
                  saved={savedAsins.has(book.asin)}
                  onOpenPreview={onOpenPreview}
                  onToggleSave={onToggleSave}
                />
              ))}
            </div>
          ) : (
            <div className="space-y-3 pb-6">
              {browseResults.map((book) => (
                <BookCard
                  key={book.asin}
                  book={book}
                  variant="detailed"
                  selected={selectedAsin === book.asin}
                  saved={savedAsins.has(book.asin)}
                  bayesianScore={computeBayesianScore(book.rating, book.numRatings, globalMean)}
                  onSelect={onSelectInspector}
                  onToggleSave={onToggleSave}
                  onOpenGraph={onOpenGraph}
                />
              ))}
            </div>
          )}
        </>
      )}

      {/* HUB 2: GENRES & MOODS (+ Dedicated Mood Detail Page) */}
      {hubTab === 'moods' && !activeMoodObj && (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-5 pb-6">
          {EXPLORE_MOODS.map((mood) => {
            const matches = catalog.filter(mood.match);
            return (
              <button
                key={mood.id}
                type="button"
                onClick={() => setActiveMoodId(mood.id)}
                className="group relative rounded-2xl overflow-hidden border border-white/[0.1] hover:border-white/[0.25] min-h-[240px] text-left p-6 flex flex-col justify-between bg-[#101420] transition-all duration-200 hover:-translate-y-1"
              >
                <img
                  src={mood.bannerImage}
                  alt={mood.title}
                  className="absolute inset-0 w-full h-full object-cover opacity-55 group-hover:scale-[1.04] transition-transform duration-300"
                />
                <div
                  className="absolute inset-0 bg-gradient-to-t from-[#090C12] via-[#090C12]/65 to-[#090C12]/25"
                  aria-hidden="true"
                />

                <div className="relative z-10 flex items-center justify-between">
                  <span className="text-xs font-mono text-[#E5A93C]">
                    {matches.length} stories
                  </span>
                  <div className="flex -space-x-2">
                    {matches.slice(0, 3).map((b) => (
                      <BookCover
                        key={b.asin}
                        src={b.imageUrl}
                        title={b.title}
                        className="w-9 h-9 rounded-md border border-[#090C12] shadow-lg"
                      />
                    ))}
                  </div>
                </div>

                <div className="relative z-10 space-y-1.5">
                  <h2 className="font-editorial text-2xl font-semibold text-white">
                    {mood.title}
                  </h2>
                  <p className="text-xs text-[#CBD5E1] leading-relaxed">{mood.tagline}</p>
                </div>
              </button>
            );
          })}
        </div>
      )}

      {hubTab === 'moods' && activeMoodObj && (
        <div className="space-y-6 pb-8">
          <button
            type="button"
            onClick={() => setActiveMoodId(null)}
            className="inline-flex items-center gap-1.5 text-xs text-[#94A0B8] hover:text-white"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            Back to all Genres & Moods
          </button>

          <div className="relative rounded-2xl overflow-hidden border border-white/[0.1] min-h-[210px] p-7 flex flex-col justify-end">
            <img
              src={activeMoodObj.bannerImage}
              alt={activeMoodObj.title}
              className="absolute inset-0 w-full h-full object-cover opacity-60"
            />
            <div
              className="absolute inset-0 bg-gradient-to-r from-[#090C12]/95 via-[#090C12]/70 to-transparent"
              aria-hidden="true"
            />
            <div className="relative z-10 max-w-2xl space-y-2">
              <p className="text-xs font-medium text-[#E5A93C]">
                Curated Mood · {activeMoodBooks.length} Audiobooks
              </p>
              <h2 className="font-editorial text-3xl font-semibold text-white">
                {activeMoodObj.title}
              </h2>
              <p className="text-sm text-[#CBD5E1]">{activeMoodObj.tagline}</p>
            </div>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-[repeat(auto-fill,minmax(184px,1fr))] gap-3.5 sm:gap-5">
            {activeMoodBooks.map((book) => (
              <StreamingCard
                key={book.asin}
                book={book}
                saved={savedAsins.has(book.asin)}
                onOpenPreview={onOpenPreview}
                onToggleSave={onToggleSave}
              />
            ))}
          </div>
        </div>
      )}

      {/* HUB 3: NARRATORS SHOWCASE (+ Dedicated Narrator Profile Page) */}
      {hubTab === 'narrators' && !activeNarratorObj && (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-5 pb-6">
          {narratorList.map((narr) => (
            <button
              key={narr.name}
              type="button"
              onClick={() => setActiveNarrator(narr.name)}
              className="group text-left rounded-2xl border border-white/[0.08] bg-[#101420] hover:bg-[#151B2B] hover:border-white/[0.2] p-5 transition-all duration-150 space-y-4"
            >
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <h2 className="font-editorial text-xl font-semibold text-white group-hover:text-[#E5A93C] transition-colors truncate">
                    {narr.name}
                  </h2>
                  <p className="text-xs text-[#8E9BB3] font-mono tabular-nums mt-1">
                    ★ {narr.avgRating.toFixed(2)} · {formatCompactNumber(narr.totalRatings)} ratings ·{' '}
                    {formatHoursOnly(narr.totalMinutes)}
                  </p>
                </div>
                <span className="font-mono text-xs text-[#94A0B8] shrink-0">
                  {narr.bookCount} {narr.bookCount === 1 ? 'title' : 'titles'}
                </span>
              </div>

              <div className="grid grid-cols-4 gap-2">
                {narr.topBooks.slice(0, 4).map((b) => (
                  <BookCover
                    key={b.asin}
                    src={b.imageUrl}
                    title={b.title}
                    className="aspect-square rounded-lg"
                  />
                ))}
              </div>
            </button>
          ))}
        </div>
      )}

      {hubTab === 'narrators' && activeNarratorObj && (
        <div className="space-y-6 pb-8">
          <button
            type="button"
            onClick={() => setActiveNarrator(null)}
            className="inline-flex items-center gap-1.5 text-xs text-[#94A0B8] hover:text-white"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            Back to all Narrators
          </button>

          <div className="rounded-2xl border border-white/[0.09] bg-[#101420] p-6 sm:p-8 flex flex-wrap items-center justify-between gap-6">
            <div className="flex items-center gap-5">
              <div className="w-16 h-16 rounded-full bg-[#182035] border border-white/[0.12] flex items-center justify-center text-[#E5A93C] shrink-0">
                <Mic className="w-7 h-7" />
              </div>
              <div className="space-y-1">
                <p className="text-xs text-[#E5A93C] font-medium">Voice Performer Showcase</p>
                <h2 className="font-editorial text-3xl font-semibold text-white">
                  {activeNarratorObj.name}
                </h2>
                <p className="text-xs text-[#94A0B8] font-mono tabular-nums">
                  {activeNarratorBooks.length} loaded titles · ★{' '}
                  {activeNarratorObj.avgRating ? activeNarratorObj.avgRating.toFixed(2) : '—'} ·{' '}
                  {formatHoursOnly(activeNarratorObj.totalMinutes)} total audio
                </p>
              </div>
            </div>

            <button
              type="button"
              disabled={hubFetchLoading}
              onClick={() => handleLoadMoreNarrator(activeNarratorObj.name)}
              className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-[#E5A93C] hover:bg-[#EEB64E] disabled:opacity-60 text-[#090C12] text-xs font-semibold whitespace-nowrap shrink-0"
            >
              {hubFetchLoading ? (
                <Loader2 className="w-4 h-4 animate-spin" />
              ) : (
                <Globe className="w-4 h-4" />
              )}
              Load More from LibexDB
            </button>
          </div>

          <div className="grid grid-cols-2 sm:grid-cols-[repeat(auto-fill,minmax(184px,1fr))] gap-3.5 sm:gap-5">
            {activeNarratorBooks.map((book) => (
              <StreamingCard
                key={book.asin}
                book={book}
                saved={savedAsins.has(book.asin)}
                onOpenPreview={onOpenPreview}
                onToggleSave={onToggleSave}
              />
            ))}
          </div>
        </div>
      )}

      {/* HUB 4: SERIES & UNIVERSES (+ Dedicated Series Box-Set Page) */}
      {hubTab === 'series' && !activeSeriesObj && (
        <div className="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-5 pb-6">
          {seriesList.map((ser) => (
            <button
              key={ser.key}
              type="button"
              onClick={() => setActiveSeries(ser.name)}
              className="group text-left rounded-2xl border border-white/[0.08] bg-[#101420] hover:bg-[#151B2B] hover:border-white/[0.2] p-5 transition-all duration-150 space-y-4"
            >
              <div className="flex items-start gap-4">
                <BookCover
                  src={ser.books[0]?.imageUrl}
                  title={ser.name}
                  className="w-20 h-20 rounded-xl shrink-0 border border-white/[0.1]"
                />
                <div className="min-w-0 flex-1 space-y-1">
                  <p className="text-[11px] text-[#E5A93C] font-medium">
                    {ser.bookCount} {ser.bookCount === 1 ? 'Volume' : 'Volumes'}
                  </p>
                  <h2 className="font-editorial text-lg font-semibold text-white group-hover:text-[#E5A93C] transition-colors line-clamp-2">
                    {ser.name}
                  </h2>
                  <p className="text-xs text-[#8E9BB3] truncate">
                    {ser.books[0]?.authors.map((a) => a.name).join(', ')}
                  </p>
                  <p className="text-[11px] font-mono text-[#94A0B8] pt-0.5">
                    ★ {ser.avgRating.toFixed(2)} · {formatHoursOnly(ser.totalMinutes)}
                  </p>
                </div>
              </div>
            </button>
          ))}
        </div>
      )}

      {hubTab === 'series' && activeSeriesObj && (
        <div className="space-y-6 pb-8">
          <button
            type="button"
            onClick={() => setActiveSeries(null)}
            className="inline-flex items-center gap-1.5 text-xs text-[#94A0B8] hover:text-white"
          >
            <ArrowLeft className="w-3.5 h-3.5" />
            Back to all Series & Universes
          </button>

          <div className="rounded-2xl border border-white/[0.09] bg-[#101420] p-6 sm:p-8 flex flex-wrap items-center justify-between gap-6">
            <div className="flex items-center gap-5">
              <BookCover
                src={activeSeriesObj.books[0]?.imageUrl}
                title={activeSeriesObj.name}
                className="w-24 h-24 rounded-xl shrink-0 border border-white/[0.12]"
              />
              <div className="space-y-1.5">
                <p className="text-xs font-medium text-[#E5A93C]">Series Universe</p>
                <h2 className="font-editorial text-3xl font-semibold text-white">
                  {activeSeriesObj.name}
                </h2>
                <p className="text-xs text-[#94A0B8] font-mono tabular-nums">
                  {activeSeriesObj.books[0]?.authors.map((a) => a.name).join(', ')} ·{' '}
                  {activeSeriesObj.bookCount} indexed volumes · ★{' '}
                  {activeSeriesObj.avgRating.toFixed(2)} ·{' '}
                  {formatHoursOnly(activeSeriesObj.totalMinutes)}
                </p>
              </div>
            </div>

            <div className="flex flex-wrap items-center gap-2.5">
              <button
                type="button"
                disabled={hubFetchLoading}
                onClick={() =>
                  handleLoadCompleteSeries(activeSeriesObj.asin, activeSeriesObj.name)
                }
                className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl bg-[#E5A93C] hover:bg-[#EEB64E] disabled:opacity-60 text-[#090C12] text-xs font-semibold whitespace-nowrap shrink-0"
              >
                {hubFetchLoading ? (
                  <Loader2 className="w-4 h-4 animate-spin" />
                ) : (
                  <Globe className="w-4 h-4" />
                )}
                Load Full Series from LibexDB
              </button>
              {activeSeriesObj.books[0] && (
                <button
                  type="button"
                  onClick={() => onOpenGraph(activeSeriesObj.books[0])}
                  className="inline-flex items-center gap-2 px-4 py-2.5 rounded-xl border border-white/[0.14] text-white hover:bg-white/[0.07] text-xs font-medium whitespace-nowrap shrink-0"
                >
                  <GitFork className="w-3.5 h-3.5 text-[#A5B4FC]" />
                  Map in Graph
                </button>
              )}
            </div>
          </div>

          {/* Netflix Seasons / Episodes Style Numbered Volume List */}
          <div className="space-y-3">
            <h3 className="text-sm font-semibold text-[#CBD5E1]">Listening Order</h3>
            <div className="divide-y divide-white/[0.06] rounded-2xl border border-white/[0.08] bg-[#0E1320] overflow-hidden">
              {activeSeriesObj.books.map((book, idx) => {
                const pos =
                  book.series.find(
                    (s) => s.name.toLowerCase() === activeSeriesObj.name.toLowerCase()
                  )?.position || String(idx + 1);
                return (
                  <button
                    key={book.asin}
                    type="button"
                    onClick={() => onOpenPreview(book)}
                    className="w-full flex items-center gap-3 sm:gap-5 p-3.5 sm:p-4 text-left hover:bg-white/[0.04] transition-colors"
                  >
                    <span className="font-editorial text-xl sm:text-2xl font-semibold text-[#64708A] w-7 sm:w-10 text-center shrink-0">
                      {pos}
                    </span>
                    <BookCover
                      src={book.imageUrl}
                      title={book.title}
                      className="w-12 h-12 sm:w-16 sm:h-16 rounded-lg shrink-0"
                    />
                    <div className="min-w-0 flex-1 space-y-1">
                      <h4 className="text-sm sm:text-base font-semibold text-white truncate">{book.title}</h4>
                      <p className="text-xs text-[#94A0B8] line-clamp-2 leading-relaxed">
                        {book.description || book.summary}
                      </p>
                      <p className="text-[11px] text-[#7D8AA3] truncate">
                        Narrated by {book.narrators.map((n) => n.name).join(', ') || 'Uncredited'}
                      </p>
                    </div>
                    <div className="text-right font-mono tabular-nums text-xs shrink-0 space-y-1">
                      <p className="inline-flex items-center gap-1 text-[#E5A93C] font-medium">
                        <Star className="w-3 h-3 fill-[#E5A93C]" />
                        {book.rating ? book.rating.toFixed(2) : '—'}
                      </p>
                      <p className="text-[#94A0B8]">{formatDuration(book.lengthMinutes)}</p>
                    </div>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
