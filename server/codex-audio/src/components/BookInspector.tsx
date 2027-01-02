import { useEffect, useMemo, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  Bookmark,
  BookmarkCheck,
  ChevronDown,
  ChevronUp,
  ExternalLink,
  GitFork,
  Globe,
  Layers,
  Loader2,
  X,
} from 'lucide-react';
import type { Audiobook, ChapterItem, UserCollection } from '../types/audiobook';
import {
  fetchLibexBookByRegion,
  fetchLibexChapters,
} from '../services/libexApi';
import {
  cleanHtmlSummary,
  formatBookFormat,
  formatChapterDuration,
  formatCompactNumber,
  formatDuration,
  formatReleaseDate,
  getPrimaryGenres,
  getSecondaryTags,
} from '../utils/formatters';
import { computeBayesianScore, computeCatalogMeanRating } from '../utils/rankings';
import { findSimilarBooks } from '../utils/graph';
import {
  BACKDROP_ENTER,
  BACKDROP_EXIT,
  ICON_SWAP_TRANSITION,
  POPOVER_ENTER,
  POPOVER_EXIT,
  SPRING_POLISH,
  SUBTLE_EXIT,
} from '../utils/motion';
import { BookCover } from './BookCover';

interface BookInspectorProps {
  book: Audiobook | null;
  catalog: Audiobook[];
  collections: UserCollection[];
  onClose: () => void;
  onSelectBook: (book: Audiobook) => void;
  onExploreFilter: (preset: { query?: string; genre?: string; narrator?: string }) => void;
  onOpenGraph: (book: Audiobook) => void;
  onToggleBookInCollection: (collectionId: string, asin: string) => void;
}

const REGION_OPTIONS = ['us', 'uk', 'ca', 'au', 'de'];

export function BookInspector({
  book,
  catalog,
  collections,
  onClose,
  onSelectBook,
  onExploreFilter,
  onOpenGraph,
  onToggleBookInCollection,
}: BookInspectorProps) {
  const [expandedSummary, setExpandedSummary] = useState(false);
  const [chaptersOpen, setChaptersOpen] = useState(false);
  const [chaptersLoading, setChaptersLoading] = useState(false);
  const [chapters, setChapters] = useState<ChapterItem[]>([]);
  const [chaptersLoadedAsin, setChaptersLoadedAsin] = useState<string | null>(null);

  const [activeRegion, setActiveRegion] = useState<string>('us');
  const [regionalBook, setRegionalBook] = useState<Audiobook | null>(null);
  const [regionLoading, setRegionLoading] = useState(false);
  const [regionError, setRegionError] = useState<string | null>(null);

  const [collectionMenuOpen, setCollectionMenuOpen] = useState(false);

  useEffect(() => {
    if (!book) return;
    setExpandedSummary(false);
    setChaptersOpen(false);
    setChapters([]);
    setChaptersLoadedAsin(null);
    setActiveRegion(book.region || 'us');
    setRegionalBook(null);
    setRegionError(null);
    setCollectionMenuOpen(false);
  }, [book?.asin]);

  const activeBook = regionalBook || book;
  const globalMean = useMemo(() => computeCatalogMeanRating(catalog), [catalog]);

  const similarBooks = useMemo(() => {
    if (!book) return [];
    return findSimilarBooks(book, catalog, 5);
  }, [book, catalog]);

  if (!book || !activeBook) return null;

  const currentBook = book;
  const currentActive = activeBook;

  const bayesianScore = computeBayesianScore(
    currentActive.rating,
    currentActive.numRatings,
    globalMean,
    1500
  );
  const primaryGenres = getPrimaryGenres(currentActive);
  const secondaryTags = getSecondaryTags(currentActive);
  const cleanedSummary = cleanHtmlSummary(currentActive.summary || currentActive.description);

  const savedInCollections = collections.filter((c) => c.asins.includes(currentBook.asin));
  const isSavedAnywhere = savedInCollections.length > 0;

  async function handleToggleChapters() {
    const next = !chaptersOpen;
    setChaptersOpen(next);
    if (next && chaptersLoadedAsin !== currentActive.asin) {
      setChaptersLoading(true);
      const res = await fetchLibexChapters(currentActive.asin, activeRegion);
      setChapters(res.chapters);
      setChaptersLoadedAsin(currentActive.asin);
      setChaptersLoading(false);
    }
  }

  async function handleSwitchRegion(regionCode: string) {
    setActiveRegion(regionCode);
    setRegionError(null);
    if (regionCode === (currentBook.region || 'us')) {
      setRegionalBook(null);
      return;
    }
    setRegionLoading(true);
    const fetched = await fetchLibexBookByRegion(currentBook.asin, regionCode);
    setRegionLoading(false);
    if (fetched) {
      setRegionalBook(fetched);
    } else {
      setRegionError(`No separate ${regionCode.toUpperCase()} edition indexed for ${currentBook.asin}.`);
    }
  }

  return (
    <motion.div
      initial={{ opacity: 0 }}
      animate={{ opacity: 1, transition: BACKDROP_ENTER }}
      exit={{ opacity: 0, transition: BACKDROP_EXIT }}
      className="fixed inset-0 z-50 flex justify-end bg-[#05070C]/75 backdrop-blur-sm xl:static xl:inset-auto xl:z-auto xl:bg-transparent xl:backdrop-blur-none xl:block xl:shrink-0 xl:h-full"
      onClick={onClose}
    >
      <motion.aside
        initial={{ x: 24, opacity: 0 }}
        animate={{ x: 0, opacity: 1, transition: SPRING_POLISH }}
        exit={{ x: 12, opacity: 0, transition: SUBTLE_EXIT }}
        aria-label="Audiobook Detail Inspector"
        onClick={(e) => e.stopPropagation()}
        className="w-full max-w-[420px] xl:w-[416px] shrink-0 h-full border-l border-white/[0.08] bg-[#0D111C]/96 xl:bg-[#0D111C]/92 backdrop-blur-xl flex flex-col overflow-hidden shadow-2xl xl:shadow-none"
      >
      {/* Inspector Header */}
      <div className="flex items-center justify-between px-5 py-3.5 border-b border-white/[0.08] shrink-0">
        <div className="flex items-center gap-2 text-xs text-[#94A0B8]">
          <span className="font-medium text-[#EDF0F7]">Metadata Inspector</span>
          <span aria-hidden="true">·</span>
          <span className="font-mono text-[11px]">{activeBook.asin}</span>
        </div>
        <button
          type="button"
          onClick={onClose}
          aria-label="Close detail inspector"
          className="p-1.5 rounded-md text-[#94A0B8] hover:text-white hover:bg-white/[0.07] transition-colors"
        >
          <X className="w-4 h-4" />
        </button>
      </div>

      {/* Scrollable Body */}
      <div className="flex-1 overflow-y-auto px-5 py-5 space-y-6">
        {/* Hero Block */}
        <div className="flex items-start gap-4">
          <BookCover
            src={activeBook.imageUrl}
            title={activeBook.title}
            author={activeBook.authors[0]?.name}
            className="w-24 h-24 rounded-lg shrink-0 border border-white/[0.08]"
          />
          <div className="min-w-0 flex-1">
            {activeBook.series[0] && (
              <button
                type="button"
                onClick={() => onExploreFilter({ query: activeBook.series[0].name })}
                className="text-xs text-[#A5B4FC] hover:text-[#C7D2FE] text-left truncate block max-w-full mb-1"
              >
                {activeBook.series[0].name}
                {activeBook.series[0].position ? ` · Book ${activeBook.series[0].position}` : ''}
              </button>
            )}
            <h2 className="font-editorial text-lg font-semibold text-[#F8FAFC] leading-snug">
              {activeBook.title}
            </h2>
            {activeBook.subtitle && (
              <p className="text-xs text-[#94A0B8] mt-1 line-clamp-2">{activeBook.subtitle}</p>
            )}
          </div>
        </div>

        {/* Primary Discovery Actions (Strictly Metadata / Research, Zero Playback) */}
        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={() => onOpenGraph(book)}
            className="flex-1 inline-flex items-center justify-center gap-2 px-3.5 py-2 rounded-lg bg-[#6366F1] hover:bg-[#5558E6] text-white text-xs font-medium transition-colors whitespace-nowrap shrink-0"
          >
            <GitFork className="w-3.5 h-3.5" />
            Explore in Graph
          </button>

          <div className="relative">
            <motion.button
              type="button"
              whileTap={{ scale: 0.97 }}
              onClick={() => setCollectionMenuOpen((prev) => !prev)}
              aria-expanded={collectionMenuOpen}
              className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg border text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                isSavedAnywhere
                  ? 'border-[#E5A93C]/45 bg-[#E5A93C]/12 text-[#F5C76B]'
                  : 'border-white/[0.12] bg-white/[0.03] text-[#EDF0F7] hover:bg-white/[0.07]'
              }`}
            >
              <AnimatePresence mode="wait" initial={false}>
                <motion.span
                  key={isSavedAnywhere ? 'saved' : 'unsaved'}
                  initial={{ opacity: 0, scale: 0.84, filter: 'blur(2px)' }}
                  animate={{ opacity: 1, scale: 1, filter: 'blur(0px)' }}
                  exit={{ opacity: 0, scale: 0.9, filter: 'blur(2px)' }}
                  transition={ICON_SWAP_TRANSITION}
                  className="inline-flex items-center"
                >
                  {isSavedAnywhere ? (
                    <BookmarkCheck className="w-3.5 h-3.5" />
                  ) : (
                    <Bookmark className="w-3.5 h-3.5" />
                  )}
                </motion.span>
              </AnimatePresence>
              {isSavedAnywhere ? `Saved (${savedInCollections.length})` : 'Save'}
            </motion.button>

            <AnimatePresence>
              {collectionMenuOpen && (
                <motion.div
                  key="collection-popover"
                  initial={{ opacity: 0, scale: 0.95, y: -4 }}
                  animate={{ opacity: 1, scale: 1, y: 0, transition: POPOVER_ENTER }}
                  exit={{ opacity: 0, scale: 0.97, y: -2, transition: POPOVER_EXIT }}
                  className="absolute right-0 mt-2 w-60 rounded-xl border border-white/[0.12] bg-[#131826] shadow-2xl p-2 z-30 origin-top-right"
                >
                  <p className="px-2.5 py-1.5 text-[11px] text-[#94A0B8] font-medium">
                    Assign to collection
                  </p>
                  <div className="space-y-0.5 max-h-48 overflow-y-auto">
                    {collections.map((col) => {
                      const included = col.asins.includes(book.asin);
                      return (
                        <button
                          key={col.id}
                          type="button"
                          onClick={() => onToggleBookInCollection(col.id, book.asin)}
                          className="w-full flex items-center justify-between gap-2 px-2.5 py-2 rounded-lg text-xs text-left hover:bg-white/[0.06] transition-colors"
                        >
                          <span className="text-[#EDF0F7] truncate">{col.name}</span>
                          <span className="text-[11px] font-mono text-[#A5B4FC] shrink-0">
                            {included ? 'Saved' : '+ Add'}
                          </span>
                        </button>
                      );
                    })}
                  </div>
                </motion.div>
              )}
            </AnimatePresence>
          </div>
        </div>

        {/* Quality & Volume Metrics Strip */}
        <div className="grid grid-cols-3 gap-3 py-3.5 border-y border-white/[0.08]">
          <div>
            <p className="text-[11px] text-[#7D8AA3]">Bayesian Score</p>
            <p className="mt-0.5 font-mono tabular-nums text-base font-semibold text-[#E5A93C]">
              {bayesianScore.toFixed(2)}
            </p>
          </div>
          <div>
            <p className="text-[11px] text-[#7D8AA3]">Raw Rating</p>
            <p className="mt-0.5 font-mono tabular-nums text-base font-semibold text-[#F3F5FA]">
              {activeBook.rating ? activeBook.rating.toFixed(2) : '—'}
              <span className="text-xs font-normal text-[#8E9BB3] ml-1">
                ({formatCompactNumber(activeBook.numRatings)})
              </span>
            </p>
          </div>
          <div>
            <p className="text-[11px] text-[#7D8AA3]">Runtime</p>
            <p className="mt-0.5 font-mono tabular-nums text-base font-semibold text-[#F3F5FA]">
              {formatDuration(activeBook.lengthMinutes)}
            </p>
          </div>
        </div>

        {/* People & Series */}
        <div className="space-y-3 text-xs">
          <div className="flex items-start justify-between gap-4">
            <span className="text-[#7D8AA3] shrink-0">Authors</span>
            <div className="text-right flex flex-wrap justify-end gap-x-2 gap-y-1">
              {activeBook.authors.length > 0 ? (
                activeBook.authors.map((author, idx) => (
                  <span key={`${author.name}-${idx}`} className="inline-flex items-center gap-2">
                    {idx > 0 && <span className="text-[#64708A]" aria-hidden="true">·</span>}
                    <button
                      type="button"
                      onClick={() => onExploreFilter({ query: author.name })}
                      className="text-[#EDF0F7] hover:text-[#A5B4FC] underline decoration-white/20 underline-offset-2"
                    >
                      {author.name}
                    </button>
                  </span>
                ))
              ) : (
                <span className="text-[#94A0B8]">Unlisted</span>
              )}
            </div>
          </div>

          <div className="flex items-start justify-between gap-4">
            <span className="text-[#7D8AA3] shrink-0">Narrators</span>
            <div className="text-right flex flex-wrap justify-end gap-x-2 gap-y-1">
              {activeBook.narrators.length > 0 ? (
                activeBook.narrators.map((narrator, idx) => (
                  <span key={`${narrator.name}-${idx}`} className="inline-flex items-center gap-2">
                    {idx > 0 && <span className="text-[#64708A]" aria-hidden="true">·</span>}
                    <button
                      type="button"
                      onClick={() => onExploreFilter({ narrator: narrator.name })}
                      className="text-[#EDF0F7] hover:text-[#A5B4FC] underline decoration-white/20 underline-offset-2"
                    >
                      {narrator.name}
                    </button>
                  </span>
                ))
              ) : (
                <span className="text-[#94A0B8]">Uncredited</span>
              )}
            </div>
          </div>

          {activeBook.series.length > 0 && (
            <div className="flex items-start justify-between gap-4">
              <span className="text-[#7D8AA3] shrink-0">Series</span>
              <div className="text-right space-y-1">
                {activeBook.series.map((s) => (
                  <div key={`${s.name}-${s.position}`}>
                    <button
                      type="button"
                      onClick={() => onExploreFilter({ query: s.name })}
                      className="text-[#A5B4FC] hover:text-[#C7D2FE]"
                    >
                      {s.name}
                      {s.position ? ` (Book ${s.position})` : ''}
                    </button>
                  </div>
                ))}
              </div>
            </div>
          )}
        </div>

        {/* Full Metadata Attribute Grid */}
        <div className="pt-4 border-t border-white/[0.08] grid grid-cols-2 gap-x-4 gap-y-3 text-xs">
          <div>
            <p className="text-[#7D8AA3]">Release Date</p>
            <p className="text-[#EDF0F7] font-mono tabular-nums mt-0.5">
              {formatReleaseDate(activeBook.releaseDate)}
            </p>
          </div>
          <div>
            <p className="text-[#7D8AA3]">Publisher</p>
            <p className="text-[#EDF0F7] truncate mt-0.5">{activeBook.publisher || 'Independent'}</p>
          </div>
          <div>
            <p className="text-[#7D8AA3]">Edition Format</p>
            <p className="text-[#EDF0F7] mt-0.5">{formatBookFormat(activeBook.bookFormat)}</p>
          </div>
          <div>
            <p className="text-[#7D8AA3]">Reviews Indexed</p>
            <p className="text-[#EDF0F7] font-mono tabular-nums mt-0.5">
              {activeBook.numReviews.toLocaleString()}
            </p>
          </div>
          <div>
            <p className="text-[#7D8AA3]">Language</p>
            <p className="text-[#EDF0F7] capitalize mt-0.5">{activeBook.language}</p>
          </div>
          <div>
            <p className="text-[#7D8AA3]">Attributes</p>
            <p className="text-[#EDF0F7] mt-0.5">
              {[
                activeBook.whisperSync ? 'Whispersync' : null,
                activeBook.hasPdf ? 'PDF' : null,
                activeBook.explicit ? 'Explicit' : null,
              ]
                .filter(Boolean)
                .join(' · ') || 'Standard'}
            </p>
          </div>
        </div>

        {/* Genres & Tags (Unboxed clean typography with interactive filter jumps) */}
        <div className="pt-4 border-t border-white/[0.08] space-y-2.5">
          <p className="text-xs font-medium text-[#CBD5E1]">Genres & Story Tags</p>
          {primaryGenres.length > 0 && (
            <div className="text-xs leading-relaxed text-[#EDF0F7]">
              {primaryGenres.map((genre, idx) => (
                <span key={genre}>
                  {idx > 0 && <span className="text-[#64708A] mx-1.5" aria-hidden="true">·</span>}
                  <button
                    type="button"
                    onClick={() => onExploreFilter({ genre })}
                    className="hover:text-[#A5B4FC] transition-colors"
                  >
                    {genre}
                  </button>
                </span>
              ))}
            </div>
          )}
          {secondaryTags.length > 0 && (
            <div className="text-xs leading-relaxed text-[#8E9BB3]">
              {secondaryTags.map((tag, idx) => (
                <span key={tag}>
                  {idx > 0 && <span className="text-[#525E75] mx-1.5" aria-hidden="true">/</span>}
                  <button
                    type="button"
                    onClick={() => onExploreFilter({ genre: tag })}
                    className="hover:text-[#EDF0F7] transition-colors"
                  >
                    {tag}
                  </button>
                </span>
              ))}
            </div>
          )}
        </div>

        {/* Editorial Summary */}
        <div className="pt-4 border-t border-white/[0.08] space-y-2">
          <p className="text-xs font-medium text-[#CBD5E1]">Editorial Summary</p>
          <p
            className={`text-xs text-[#9AA6BD] leading-relaxed whitespace-pre-line ${
              expandedSummary ? '' : 'line-clamp-5'
            }`}
          >
            {cleanedSummary}
          </p>
          {cleanedSummary.length > 260 && (
            <button
              type="button"
              onClick={() => setExpandedSummary((prev) => !prev)}
              className="text-xs text-[#A5B4FC] hover:text-[#C7D2FE] inline-flex items-center gap-1"
            >
              {expandedSummary ? 'Collapse summary' : 'Read full summary'}
            </button>
          )}
        </div>

        {/* Live Chapter Structure from LibexDB */}
        <div className="pt-4 border-t border-white/[0.08]">
          <button
            type="button"
            onClick={handleToggleChapters}
            aria-expanded={chaptersOpen}
            className="w-full flex items-center justify-between text-xs font-medium text-[#CBD5E1] hover:text-white"
          >
            <span className="inline-flex items-center gap-2">
              <Layers className="w-3.5 h-3.5 text-[#818CF8]" />
              Chapter Structure (Live LibexDB)
            </span>
            {chaptersOpen ? (
              <ChevronUp className="w-4 h-4 text-[#7D8AA3]" />
            ) : (
              <ChevronDown className="w-4 h-4 text-[#7D8AA3]" />
            )}
          </button>

          <AnimatePresence>
            {chaptersOpen && (
              <motion.div
                key="chapters-panel"
                initial={{ opacity: 0, y: -6 }}
                animate={{ opacity: 1, y: 0, transition: POPOVER_ENTER }}
                exit={{ opacity: 0, y: -3, transition: POPOVER_EXIT }}
                className="mt-3 space-y-1.5 max-h-56 overflow-y-auto pr-1"
              >
                {chaptersLoading ? (
                  <div className="flex items-center gap-2 text-xs text-[#8E9BB3] py-3">
                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                    Querying chapter metadata from LibexDB...
                  </div>
                ) : chapters.length > 0 ? (
                  chapters.slice(0, 30).map((ch, idx) => (
                    <div
                      key={`${ch.title}-${idx}`}
                      className="flex items-center justify-between gap-3 py-1.5 border-b border-white/[0.04] text-xs"
                    >
                      <span className="text-[#CBD5E1] truncate">
                        <span className="font-mono text-[#64708A] mr-2">
                          {String(idx + 1).padStart(2, '0')}
                        </span>
                        {ch.title}
                      </span>
                      <span className="font-mono tabular-nums text-[#7D8AA3] shrink-0">
                        {formatChapterDuration(ch.lengthMs)}
                      </span>
                    </div>
                  ))
                ) : (
                  <p className="text-xs text-[#7D8AA3] py-2">
                    No chapter timestamps indexed for this region.
                  </p>
                )}
              </motion.div>
            )}
          </AnimatePresence>
        </div>

        {/* Regional Editions */}
        <div className="pt-4 border-t border-white/[0.08] space-y-2.5">
          <div className="flex items-center justify-between">
            <span className="text-xs font-medium text-[#CBD5E1] inline-flex items-center gap-1.5">
              <Globe className="w-3.5 h-3.5 text-[#7D8AA3]" />
              Regional Editions
            </span>
            <span className="text-[11px] font-mono text-[#7D8AA3]">
              Indexed: {(book.regions || [book.region]).map((r) => r.toUpperCase()).join(' · ')}
            </span>
          </div>
          <div className="flex items-center gap-1.5">
            {REGION_OPTIONS.map((reg) => {
              const isSelected = activeRegion === reg;
              return (
                <button
                  key={reg}
                  type="button"
                  onClick={() => handleSwitchRegion(reg)}
                  className={`px-2.5 py-1 rounded-md text-xs font-mono uppercase transition-colors ${
                    isSelected
                      ? 'bg-[#6366F1]/25 text-[#C7D2FE] border border-[#6366F1]/50'
                      : 'bg-white/[0.03] text-[#8E9BB3] border border-white/[0.07] hover:text-white hover:bg-white/[0.07]'
                  }`}
                >
                  {reg}
                </button>
              );
            })}
            {regionLoading && <Loader2 className="w-3.5 h-3.5 animate-spin text-[#818CF8] ml-1" />}
          </div>
          {regionError && <p className="text-[11px] text-[#94A0B8]">{regionError}</p>}
        </div>

        {/* Similar & Related Books */}
        {similarBooks.length > 0 && (
          <div className="pt-4 border-t border-white/[0.08] space-y-3">
            <p className="text-xs font-medium text-[#CBD5E1]">Metadata-Similar Titles</p>
            <div className="space-y-2">
              {similarBooks.map(({ book: simBook, reasons }) => (
                <button
                  key={simBook.asin}
                  type="button"
                  onClick={() => onSelectBook(simBook)}
                  className="w-full text-left flex items-center gap-3 p-2 rounded-lg hover:bg-white/[0.05] transition-colors"
                >
                  <BookCover
                    src={simBook.imageUrl}
                    title={simBook.title}
                    author={simBook.authors[0]?.name}
                    className="w-10 h-10 rounded shrink-0"
                  />
                  <div className="min-w-0 flex-1">
                    <p className="text-xs font-medium text-[#EDF0F7] truncate">{simBook.title}</p>
                    <p className="text-[11px] text-[#8E9BB3] truncate">{reasons[0]}</p>
                  </div>
                  <span className="font-mono tabular-nums text-[11px] text-[#E5A93C] shrink-0">
                    {simBook.rating ? simBook.rating.toFixed(2) : '—'}
                  </span>
                </button>
              ))}
            </div>
          </div>
        )}

        {/* External Reference */}
        {activeBook.link && (
          <div className="pt-3 border-t border-white/[0.08]">
            <a
              href={activeBook.link}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1.5 text-xs text-[#8E9BB3] hover:text-[#EDF0F7] transition-colors"
            >
              View source record on Audible
              <ExternalLink className="w-3 h-3" />
            </a>
          </div>
        )}
      </div>
      </motion.aside>
    </motion.div>
  );
}
