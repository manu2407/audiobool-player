import { useMemo, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  ArrowRight,
  Bookmark,
  BookmarkCheck,
  ChevronLeft,
  ChevronRight,
  Compass,
  Info,
  Mic,
  Sparkles,
  Star,
} from 'lucide-react';
import type { Audiobook, DestinationId } from '../types/audiobook';
import { EDITORIAL_SHELVES, EXPLORE_MOODS, HERO_THEMES } from '../data/editorialContent';
import {
  aggregateNarratorRankings,
  aggregateSeriesRankings,
  rankBooks,
} from '../utils/rankings';
import { findSimilarBooks } from '../utils/graph';
import { formatDuration, formatHoursOnly, formatReleaseYear } from '../utils/formatters';
import {
  HERO_COPY_ENTER,
  HERO_COPY_EXIT,
  HERO_IMAGE_TRANSITION,
  ICON_SWAP_TRANSITION,
} from '../utils/motion';
import { StreamingCard } from '../components/StreamingCard';
import { BookCover } from '../components/BookCover';

export interface ExploreJumpTarget {
  tab?: 'browse' | 'moods' | 'narrators' | 'series';
  moodId?: string;
  narratorName?: string;
  seriesName?: string;
  query?: string;
  genre?: string;
}

interface DiscoverViewProps {
  catalog: Audiobook[];
  newReleases: Audiobook[];
  savedAsins: Set<string>;
  recentAsins: string[];
  onOpenPreview: (book: Audiobook) => void;
  onToggleSave: (book: Audiobook) => void;
  onNavigate: (dest: DestinationId) => void;
  onJumpToExplore: (target: ExploreJumpTarget) => void;
}

function StreamingRow({
  title,
  subtitle,
  actionLabel,
  onAction,
  children,
}: {
  title: string;
  subtitle?: string;
  actionLabel?: string;
  onAction?: () => void;
  children: React.ReactNode;
}) {
  const scrollRef = useRef<HTMLDivElement>(null);

  function scrollDir(dir: -1 | 1) {
    if (!scrollRef.current) return;
    scrollRef.current.scrollBy({ left: dir * 720, behavior: 'smooth' });
  }

  return (
    <section className="space-y-4">
      <div className="flex items-end justify-between gap-4">
        <div className="min-w-0">
          <h2 className="font-editorial text-xl sm:text-2xl font-semibold text-white tracking-tight">
            {title}
          </h2>
          {subtitle && <p className="text-xs sm:text-sm text-[#8E9BB3] mt-0.5">{subtitle}</p>}
        </div>

        <div className="flex items-center gap-2 shrink-0">
          {actionLabel && onAction && (
            <button
              type="button"
              onClick={onAction}
              className="text-xs font-medium text-[#E5A93C] hover:text-[#F5C76B] inline-flex items-center gap-1 mr-1 whitespace-nowrap shrink-0 transition-colors"
            >
              {actionLabel}
              <ArrowRight className="w-3.5 h-3.5" />
            </button>
          )}
          <button
            type="button"
            onClick={() => scrollDir(-1)}
            aria-label={`Scroll ${title} left`}
            className="p-1.5 rounded-full border border-white/[0.1] bg-[#111521]/90 text-[#CBD5E1] hover:text-white hover:bg-white/[0.1] transition-colors"
          >
            <ChevronLeft className="w-4 h-4" />
          </button>
          <button
            type="button"
            onClick={() => scrollDir(1)}
            aria-label={`Scroll ${title} right`}
            className="p-1.5 rounded-full border border-white/[0.1] bg-[#111521]/90 text-[#CBD5E1] hover:text-white hover:bg-white/[0.1] transition-colors"
          >
            <ChevronRight className="w-4 h-4" />
          </button>
        </div>
      </div>

      <div
        ref={scrollRef}
        className="flex gap-4 overflow-x-auto pb-2 snap-x snap-mandatory scroll-smooth"
      >
        {children}
      </div>
    </section>
  );
}

export function DiscoverView({
  catalog,
  newReleases,
  savedAsins,
  recentAsins,
  onOpenPreview,
  onToggleSave,
  onNavigate,
  onJumpToExplore,
}: DiscoverViewProps) {
  const [heroIdx, setHeroIdx] = useState(0);
  const activeHero = HERO_THEMES[heroIdx] || HERO_THEMES[0];

  const featuredBook = useMemo(() => {
    for (const asin of activeHero.spotlightAsins) {
      const found = catalog.find((b) => b.asin === asin);
      if (found) return found;
    }
    return catalog[0] || null;
  }, [activeHero, catalog]);

  const topTen = useMemo(
    () => rankBooks(catalog, 'quality_adjusted', 1500).slice(0, 10),
    [catalog]
  );

  const recentBooks = useMemo(
    () =>
      recentAsins
        .map((asin) => catalog.find((b) => b.asin === asin))
        .filter((b): b is Audiobook => Boolean(b))
        .slice(0, 8),
    [recentAsins, catalog]
  );

  const anchorBook = recentBooks[0] || catalog[0] || null;
  const becauseYouViewed = useMemo(() => {
    if (!anchorBook) return [];
    return findSimilarBooks(anchorBook, catalog, 8).map((item) => item.book);
  }, [anchorBook, catalog]);

  const longestEpics = useMemo(() => rankBooks(catalog, 'longest').slice(0, 10), [catalog]);

  const featuredNarrators = useMemo(() => {
    const all = aggregateNarratorRankings(catalog);
    const multi = all.filter((n) => n.bookCount >= 2);
    return (multi.length >= 4 ? multi : all).slice(0, 4);
  }, [catalog]);

  const featuredSeries = useMemo(() => aggregateSeriesRankings(catalog).slice(0, 4), [catalog]);

  const featuredSaved = featuredBook ? savedAsins.has(featuredBook.asin) : false;

  return (
    <div className="pb-14">
      {/* Full-Bleed Netflix / Amazon Prime Cinematic Billboard Hero */}
      <section className="relative w-full min-h-[420px] sm:min-h-[470px] lg:min-h-[520px] flex flex-col justify-end overflow-hidden border-b border-white/[0.06]">
        <AnimatePresence mode="sync" initial={false}>
          <motion.img
            key={activeHero.id}
            src={activeHero.image}
            alt={activeHero.title}
            initial={{ opacity: 0, scale: 1.02 }}
            animate={{ opacity: 1, scale: 1 }}
            exit={{ opacity: 0 }}
            transition={HERO_IMAGE_TRANSITION}
            className="absolute inset-0 w-full h-full object-cover object-center"
          />
        </AnimatePresence>
        <div
          className="absolute inset-0 bg-gradient-to-r from-[#090C12]/95 via-[#090C12]/65 to-[#090C12]/20"
          aria-hidden="true"
        />
        <div
          className="absolute inset-0 bg-gradient-to-t from-[#090C12] via-[#090C12]/30 to-transparent"
          aria-hidden="true"
        />

        <div className="relative z-10 max-w-[1480px] w-full mx-auto px-4 sm:px-6 lg:px-10 pt-10 sm:pt-16 pb-8 sm:pb-10 flex flex-col lg:flex-row lg:items-end justify-between gap-6 sm:gap-8">
          {/* Primary Hero Story Hook */}
          <div className="max-w-2xl space-y-3 sm:space-y-4">
            <div className="min-h-[196px] sm:min-h-[212px] flex flex-col justify-end">
              <AnimatePresence mode="wait" initial={false}>
                <motion.div
                  key={activeHero.id}
                  initial={{ opacity: 0, y: 8, filter: 'blur(3px)' }}
                  animate={{ opacity: 1, y: 0, filter: 'blur(0px)', transition: HERO_COPY_ENTER }}
                  exit={{ opacity: 0, y: -4, filter: 'blur(2px)', transition: HERO_COPY_EXIT }}
                  className="space-y-3 sm:space-y-4"
                >
                  <p className="text-xs font-semibold tracking-wide text-[#E5A93C]">
                    {activeHero.kicker}
                    <span className="text-white/30 mx-2" aria-hidden="true">
                      ·
                    </span>
                    <span className="text-[#CBD5E1] font-normal">{activeHero.dimensionSummary}</span>
                  </p>

                  <h1 className="font-editorial text-3xl sm:text-4xl lg:text-5xl font-semibold text-white leading-[1.08] tracking-tight">
                    {activeHero.title}
                  </h1>

                  <p className="text-sm sm:text-base text-[#CBD5E1] leading-relaxed max-w-xl">
                    {activeHero.subtitle}
                  </p>

                  {featuredBook && (
                    <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-[#CBD5E1] font-mono tabular-nums">
                      <span className="text-[#94A0B8] font-sans">Featured Story:</span>
                      <span className="text-white font-sans font-medium">{featuredBook.title}</span>
                      <span className="text-white/30" aria-hidden="true">
                        ·
                      </span>
                      <span className="inline-flex items-center gap-1 text-[#E5A93C]">
                        <Star className="w-3 h-3 fill-[#E5A93C]" />
                        {featuredBook.rating?.toFixed(1)}
                      </span>
                      <span className="text-white/30" aria-hidden="true">
                        ·
                      </span>
                      <span>{formatDuration(featuredBook.lengthMinutes)}</span>
                      <span className="text-white/30" aria-hidden="true">
                        ·
                      </span>
                      <span>{formatReleaseYear(featuredBook.releaseDate)}</span>
                    </div>
                  )}
                </motion.div>
              </AnimatePresence>
            </div>

            {/* Clean, Inviting Netflix/Prime CTA Pair */}
            <div className="pt-2 flex flex-wrap items-center gap-3">
              {featuredBook && (
                <motion.button
                  type="button"
                  whileTap={{ scale: 0.97 }}
                  onClick={() => onOpenPreview(featuredBook)}
                  className="inline-flex items-center gap-2 px-6 py-3 rounded-lg bg-white hover:bg-[#E2E8F0] text-[#090C12] text-sm font-semibold transition-colors whitespace-nowrap shrink-0"
                >
                  <Info className="w-4 h-4" />
                  View Story Details
                </motion.button>
              )}

              <motion.button
                type="button"
                whileTap={{ scale: 0.97 }}
                onClick={() =>
                  onJumpToExplore({
                    tab: 'moods',
                    moodId:
                      heroIdx === 0
                        ? 'progression-litrpg'
                        : heroIdx === 1
                        ? 'epic-fantasy'
                        : 'scifi-space',
                  })
                }
                className="inline-flex items-center gap-2 px-5 py-3 rounded-lg bg-white/[0.12] hover:bg-white/[0.2] border border-white/[0.16] text-white text-sm font-medium backdrop-blur-md transition-colors whitespace-nowrap shrink-0"
              >
                <Compass className="w-4 h-4 text-[#E5A93C]" />
                Explore This World
              </motion.button>

              {featuredBook && (
                <motion.button
                  type="button"
                  whileTap={{ scale: 0.97 }}
                  onClick={() => onToggleSave(featuredBook)}
                  aria-label={featuredSaved ? 'Remove featured story from My List' : 'Add featured story to My List'}
                  className={`inline-flex items-center gap-2 px-4 py-3 rounded-lg border backdrop-blur-md text-sm font-medium transition-colors whitespace-nowrap shrink-0 ${
                    featuredSaved
                      ? 'bg-[#E5A93C]/20 border-[#E5A93C]/50 text-[#F5C76B]'
                      : 'bg-[#090C12]/60 border-white/[0.16] text-white hover:bg-[#090C12]/85'
                  }`}
                >
                  <AnimatePresence mode="wait" initial={false}>
                    <motion.span
                      key={featuredSaved ? 'saved' : 'unsaved'}
                      initial={{ opacity: 0, scale: 0.82, filter: 'blur(2px)' }}
                      animate={{ opacity: 1, scale: 1, filter: 'blur(0px)' }}
                      exit={{ opacity: 0, scale: 0.9, filter: 'blur(2px)' }}
                      transition={ICON_SWAP_TRANSITION}
                      className="inline-flex items-center shrink-0"
                    >
                      {featuredSaved ? (
                        <BookmarkCheck className="w-4 h-4" />
                      ) : (
                        <Bookmark className="w-4 h-4" />
                      )}
                    </motion.span>
                  </AnimatePresence>
                  <span>{featuredSaved ? 'In My List' : 'My List'}</span>
                </motion.button>
              )}
            </div>
          </div>

          {/* Quiet Hero Slide Switcher */}
          <div className="flex items-center gap-2.5 self-start lg:self-end shrink-0">
            <div className="flex items-center gap-1.5" role="tablist" aria-label="Featured hero stories">
              {HERO_THEMES.map((theme, idx) => (
                <button
                  key={theme.id}
                  type="button"
                  role="tab"
                  aria-selected={idx === heroIdx}
                  aria-label={`Spotlight ${idx + 1}: ${theme.title}`}
                  onClick={() => setHeroIdx(idx)}
                  className={`h-1.5 rounded-full transition-all duration-200 ${
                    idx === heroIdx ? 'w-8 bg-white' : 'w-3 bg-white/30 hover:bg-white/55'
                  }`}
                />
              ))}
            </div>
            <button
              type="button"
              onClick={() => setHeroIdx((i) => (i - 1 + HERO_THEMES.length) % HERO_THEMES.length)}
              aria-label="Previous hero spotlight"
              className="p-2 rounded-full bg-[#090C12]/65 hover:bg-[#090C12]/90 border border-white/[0.14] text-white transition-colors"
            >
              <ChevronLeft className="w-4 h-4" />
            </button>
            <button
              type="button"
              onClick={() => setHeroIdx((i) => (i + 1) % HERO_THEMES.length)}
              aria-label="Next hero spotlight"
              className="p-2 rounded-full bg-[#090C12]/65 hover:bg-[#090C12]/90 border border-white/[0.14] text-white transition-colors"
            >
              <ChevronRight className="w-4 h-4" />
            </button>
          </div>
        </div>
      </section>

      {/* Streaming Content Canvas */}
      <div className="max-w-[1480px] mx-auto px-4 sm:px-6 lg:px-10 pt-6 sm:pt-8 space-y-10 sm:space-y-12">
        {/* Quick Streaming Mood & Category Strip */}
        <section aria-label="Browse by mood" className="space-y-3">
          <div className="flex items-center justify-between">
            <p className="text-xs font-medium text-[#94A0B8]">Jump into a mood or genre</p>
            <button
              type="button"
              onClick={() => onJumpToExplore({ tab: 'moods' })}
              className="text-xs text-[#E5A93C] hover:text-[#F5C76B] inline-flex items-center gap-1"
            >
              All Genres & Moods
              <ArrowRight className="w-3.5 h-3.5" />
            </button>
          </div>
          <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-2.5">
            {EXPLORE_MOODS.map((mood) => (
              <button
                key={mood.id}
                type="button"
                onClick={() => onJumpToExplore({ tab: 'moods', moodId: mood.id })}
                className="group relative overflow-hidden rounded-xl border border-white/[0.1] hover:border-white/[0.26] px-4 py-3 text-left bg-[#101420] transition-all duration-150 hover:-translate-y-0.5"
              >
                <img
                  src={mood.bannerImage}
                  alt=""
                  aria-hidden="true"
                  className="absolute inset-0 w-full h-full object-cover opacity-45 group-hover:opacity-60 transition-opacity"
                />
                <div
                  className="absolute inset-0 bg-gradient-to-r from-[#090C12]/90 via-[#090C12]/65 to-[#090C12]/20"
                  aria-hidden="true"
                />
                <div className="relative z-10">
                  <p className="text-sm font-semibold text-white truncate">{mood.title}</p>
                  <p className="text-[11px] text-[#CBD5E1] line-clamp-1 mt-0.5">{mood.tagline}</p>
                </div>
              </button>
            ))}
          </div>
        </section>

        {/* Netflix-Style Top 10 Row */}
        <StreamingRow
          title="Top 10 Most Loved Audiobooks"
          subtitle="Highest listener consensus across thousands of ratings."
          actionLabel="Full Rankings"
          onAction={() => onNavigate('rankings')}
        >
          {topTen.map(({ book }, index) => (
            <StreamingCard
              key={book.asin}
              book={book}
              rank={index + 1}
              saved={savedAsins.has(book.asin)}
              onOpenPreview={onOpenPreview}
              onToggleSave={onToggleSave}
            />
          ))}
        </StreamingRow>

        {/* Personalized Row: Because You Explored [Title] */}
        {anchorBook && becauseYouViewed.length > 0 && (
          <StreamingRow
            title={`Because You Explored ${anchorBook.title}`}
            subtitle="Stories sharing worlds, narrators, and narrative DNA."
            actionLabel="Browse Explore"
            onAction={() => onJumpToExplore({ tab: 'browse' })}
          >
            {becauseYouViewed.map((book) => (
              <div key={book.asin} className="w-[154px] sm:w-[186px] shrink-0 snap-start">
                <StreamingCard
                  book={book}
                  saved={savedAsins.has(book.asin)}
                  onOpenPreview={onOpenPreview}
                  onToggleSave={onToggleSave}
                />
              </div>
            ))}
          </StreamingRow>
        )}

        {/* Continue Exploring Row */}
        {recentBooks.length > 0 && (
          <StreamingRow
            title="Continue Exploring"
            subtitle="Jump right back into stories you recently previewed."
          >
            {recentBooks.map((book) => (
              <div key={book.asin} className="w-[154px] sm:w-[186px] shrink-0 snap-start">
                <StreamingCard
                  book={book}
                  saved={savedAsins.has(book.asin)}
                  onOpenPreview={onOpenPreview}
                  onToggleSave={onToggleSave}
                />
              </div>
            ))}
          </StreamingRow>
        )}

        {/* Curated Editorial Streaming Carousels */}
        {EDITORIAL_SHELVES.slice(0, 3).map((shelf) => {
          const books = catalog.filter(shelf.filter).slice(0, 10);
          if (books.length === 0) return null;
          return (
            <StreamingRow
              key={shelf.id}
              title={shelf.title}
              subtitle={shelf.subtitle}
              actionLabel="See all"
              onAction={() =>
                onJumpToExplore({
                  tab: 'browse',
                  query: shelf.explorePreset.query,
                  genre: shelf.explorePreset.genre,
                  narratorName: shelf.explorePreset.narrator,
                })
              }
            >
              {books.map((book) => (
                <div key={book.asin} className="w-[154px] sm:w-[186px] shrink-0 snap-start">
                  <StreamingCard
                    book={book}
                    saved={savedAsins.has(book.asin)}
                    onOpenPreview={onOpenPreview}
                    onToggleSave={onToggleSave}
                  />
                </div>
              ))}
            </StreamingRow>
          );
        })}

        {/* Freshly Added Releases Row */}
        {newReleases.length > 0 && (
          <StreamingRow
            title="New & Noteworthy Releases"
            subtitle="Recently released unabridged audiobooks indexed from LibexDB."
            actionLabel="Explore New Releases"
            onAction={() => onJumpToExplore({ tab: 'browse' })}
          >
            {newReleases.slice(0, 10).map((book) => (
              <div key={book.asin} className="w-[154px] sm:w-[186px] shrink-0 snap-start">
                <StreamingCard
                  book={book}
                  saved={savedAsins.has(book.asin)}
                  onOpenPreview={onOpenPreview}
                  onToggleSave={onToggleSave}
                />
              </div>
            ))}
          </StreamingRow>
        )}

        {/* Prime Video Style Franchise & Voice Hubs Preview */}
        <section className="grid grid-cols-1 lg:grid-cols-2 gap-6 pt-2">
          {/* Featured Series Universes */}
          <div className="rounded-2xl border border-white/[0.08] bg-[#101420] p-6 space-y-4">
            <div className="flex items-end justify-between gap-4">
              <div>
                <h2 className="font-editorial text-xl font-semibold text-white">
                  Binge-Worthy Series Universes
                </h2>
                <p className="text-xs text-[#8E9BB3] mt-0.5">
                  Multi-book sagas organized in reading order.
                </p>
              </div>
              <button
                type="button"
                onClick={() => onJumpToExplore({ tab: 'series' })}
                className="text-xs font-medium text-[#E5A93C] hover:text-[#F5C76B] inline-flex items-center gap-1 whitespace-nowrap shrink-0"
              >
                All Series
                <ArrowRight className="w-3.5 h-3.5" />
              </button>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              {featuredSeries.map((ser) => (
                <button
                  key={ser.key}
                  type="button"
                  onClick={() => onJumpToExplore({ tab: 'series', seriesName: ser.name })}
                  className="group flex items-center gap-3 p-3 rounded-xl bg-[#0B0F19] border border-white/[0.07] hover:border-white/[0.18] hover:bg-[#131929] text-left transition-colors"
                >
                  <BookCover
                    src={ser.books[0]?.imageUrl}
                    title={ser.name}
                    className="w-14 h-14 rounded-lg shrink-0"
                  />
                  <div className="min-w-0 flex-1">
                    <p className="text-sm font-semibold text-white truncate group-hover:text-[#E5A93C] transition-colors">
                      {ser.name}
                    </p>
                    <p className="text-xs text-[#8E9BB3] truncate">
                      {ser.books[0]?.authors[0]?.name}
                    </p>
                    <p className="text-[11px] font-mono text-[#94A0B8] mt-1">
                      {ser.bookCount} {ser.bookCount === 1 ? 'book' : 'books'} · {formatHoursOnly(ser.totalMinutes)}
                    </p>
                  </div>
                </button>
              ))}
            </div>
          </div>

          {/* Featured Narrators */}
          <div className="rounded-2xl border border-white/[0.08] bg-[#101420] p-6 space-y-4">
            <div className="flex items-end justify-between gap-4">
              <div>
                <h2 className="font-editorial text-xl font-semibold text-white">
                  Iconic Narrator Voices
                </h2>
                <p className="text-xs text-[#8E9BB3] mt-0.5">
                  Discover stories through the performers listeners love most.
                </p>
              </div>
              <button
                type="button"
                onClick={() => onJumpToExplore({ tab: 'narrators' })}
                className="text-xs font-medium text-[#E5A93C] hover:text-[#F5C76B] inline-flex items-center gap-1 whitespace-nowrap shrink-0"
              >
                All Narrators
                <ArrowRight className="w-3.5 h-3.5" />
              </button>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              {featuredNarrators.map((narr) => (
                <button
                  key={narr.name}
                  type="button"
                  onClick={() => onJumpToExplore({ tab: 'narrators', narratorName: narr.name })}
                  className="group flex items-center gap-3 p-3 rounded-xl bg-[#0B0F19] border border-white/[0.07] hover:border-white/[0.18] hover:bg-[#131929] text-left transition-colors"
                >
                  <div className="w-12 h-12 rounded-full bg-[#182035] border border-white/[0.1] flex items-center justify-center shrink-0 text-[#E5A93C]">
                    <Mic className="w-5 h-5" />
                  </div>
                  <div className="min-w-0 flex-1">
                    <p className="text-sm font-semibold text-white truncate group-hover:text-[#E5A93C] transition-colors">
                      {narr.name}
                    </p>
                    <p className="text-xs text-[#8E9BB3] truncate">
                      {narr.topBooks[0]?.title}
                    </p>
                    <p className="text-[11px] font-mono text-[#94A0B8] mt-1">
                      ★ {narr.avgRating.toFixed(1)} · {narr.bookCount} titles
                    </p>
                  </div>
                </button>
              ))}
            </div>
          </div>
        </section>

        {/* Epic Long-Form Listening Row */}
        <StreamingRow
          title="Epic Worlds Over 20 Hours"
          subtitle="Settle into monumental sagas built for weeks of immersion."
          actionLabel="View Duration Leaderboard"
          onAction={() => onNavigate('rankings')}
        >
          {longestEpics.map(({ book }) => (
            <div key={book.asin} className="w-[154px] sm:w-[186px] shrink-0 snap-start">
              <StreamingCard
                book={book}
                saved={savedAsins.has(book.asin)}
                onOpenPreview={onOpenPreview}
                onToggleSave={onToggleSave}
              />
            </div>
          ))}
        </StreamingRow>

        {/* Quiet Bridge for Power Users */}
        <section className="rounded-2xl border border-white/[0.07] bg-[#0D111C] px-6 py-5 flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3">
            <Sparkles className="w-4 h-4 text-[#A5B4FC] shrink-0" />
            <p className="text-xs sm:text-sm text-[#B6C0D4]">
              Want deeper metadata tools? Switch anytime to <strong className="text-white font-medium">Rankings</strong>, the interactive{' '}
              <strong className="text-white font-medium">Relationship Graph</strong>, or the full{' '}
              <strong className="text-white font-medium">Catalogue</strong> table.
            </p>
          </div>
          <button
            type="button"
            onClick={() => onNavigate('relationships')}
            className="text-xs font-medium text-[#A5B4FC] hover:text-white whitespace-nowrap shrink-0 inline-flex items-center gap-1"
          >
            Open Relationship Map
            <ArrowRight className="w-3.5 h-3.5" />
          </button>
        </section>
      </div>
    </div>
  );
}
