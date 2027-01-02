import { useEffect, useMemo } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import {
  Bookmark,
  BookmarkCheck,
  Clock,
  Download,
  GitFork,
  PanelRight,
  Play,
  Star,
  User,
  X,
} from 'lucide-react';
import type { Audiobook } from '../types/audiobook';
import {
  cleanHtmlSummary,
  formatCompactNumber,
  formatDuration,
  formatReleaseYear,
  getPrimaryGenres,
} from '../utils/formatters';
import { findSimilarBooks } from '../utils/graph';
import {
  BACKDROP_ENTER,
  BACKDROP_EXIT,
  ICON_SWAP_TRANSITION,
  SPRING_POLISH,
  SUBTLE_EXIT,
} from '../utils/motion';
import { BookCover } from './BookCover';

interface TitlePreviewModalProps {
  book: Audiobook | null;
  catalog: Audiobook[];
  saved: boolean;
  inLibrary?: boolean;
  onClose: () => void;
  onSelectPreview: (book: Audiobook) => void;
  onToggleSave: (book: Audiobook) => void;
  onOpenFullInspector: (book: Audiobook) => void;
  onOpenGraph: (book: Audiobook) => void;
  onJumpToNarrator: (narratorName: string) => void;
  onJumpToSeries: (seriesName: string) => void;
  onJumpToGenre: (genreName: string) => void;
  onStreamBook?: (book: Audiobook) => void;
  onAcquireBook?: (book: Audiobook) => void;
}

export function TitlePreviewModal({
  book,
  catalog,
  saved,
  inLibrary = false,
  onClose,
  onSelectPreview,
  onToggleSave,
  onOpenFullInspector,
  onOpenGraph,
  onJumpToNarrator,
  onJumpToSeries,
  onJumpToGenre,
  onStreamBook,
  onAcquireBook,
}: TitlePreviewModalProps) {
  useEffect(() => {
    if (!book) return;
    function onKeyDown(e: KeyboardEvent) {
      if (e.key === 'Escape') onClose();
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [book, onClose]);

  const seriesBooks = useMemo(() => {
    if (!book || book.series.length === 0) return [];
    const primarySeries = book.series[0].name.toLowerCase();
    return catalog
      .filter((b) => b.series.some((s) => s.name.toLowerCase() === primarySeries))
      .sort((a, b) => {
        const pa = Number(
          a.series.find((s) => s.name.toLowerCase() === primarySeries)?.position || 999
        );
        const pb = Number(
          b.series.find((s) => s.name.toLowerCase() === primarySeries)?.position || 999
        );
        return pa - pb;
      });
  }, [book, catalog]);

  const similarBooks = useMemo(() => {
    if (!book) return [];
    return findSimilarBooks(book, catalog, 6);
  }, [book, catalog]);

  const authorNames = book ? book.authors.map((a) => a.name).join(', ') || 'Unknown Author' : '';
  const primaryGenres = book ? getPrimaryGenres(book) : [];
  const summary = book ? cleanHtmlSummary(book.summary || book.description) : '';
  const primarySeries = book ? book.series[0] : undefined;

  return (
    <AnimatePresence>
      {book && (
        <motion.div
          key="title-preview-backdrop"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1, transition: BACKDROP_ENTER }}
          exit={{ opacity: 0, transition: BACKDROP_EXIT }}
          className="fixed inset-0 z-50 flex items-end sm:items-center justify-center p-0 sm:p-6 bg-[#05070C]/82 backdrop-blur-md"
          role="dialog"
          aria-modal="true"
          aria-label={`${book.title} preview`}
          onClick={onClose}
        >
          <motion.div
            key="title-preview-surface"
            initial={{ opacity: 0, y: 18, scale: 0.97, filter: 'blur(4px)' }}
            animate={{ opacity: 1, y: 0, scale: 1, filter: 'blur(0px)', transition: SPRING_POLISH }}
            exit={{ opacity: 0, y: 8, scale: 0.99, filter: 'blur(2px)', transition: SUBTLE_EXIT }}
            className="w-full max-w-4xl max-h-[92vh] sm:max-h-[88vh] rounded-t-2xl sm:rounded-2xl border border-white/[0.12] bg-[#0F131F] shadow-2xl overflow-hidden flex flex-col"
            onClick={(e) => e.stopPropagation()}
          >
        <div className="flex-1 overflow-y-auto">
          {/* Cinematic Streaming Backdrop Banner */}
          <div className="relative overflow-hidden bg-[#111624] px-4 sm:px-8 pt-6 sm:pt-7 pb-6 sm:pb-8">
            {book.imageUrl && (
              <img
                src={book.imageUrl}
                alt=""
                aria-hidden="true"
                referrerPolicy="no-referrer"
                className="absolute inset-0 w-full h-full object-cover scale-110 blur-2xl opacity-30"
              />
            )}
            <div
              className="absolute inset-0 bg-gradient-to-t from-[#0F131F] via-[#0F131F]/70 to-[#090C12]/45"
              aria-hidden="true"
            />

            <button
              type="button"
              onClick={onClose}
              aria-label="Close title preview"
              className="absolute top-4 right-4 z-20 p-2 rounded-full bg-[#090C12]/75 hover:bg-[#090C12] text-[#CBD5E1] hover:text-white transition-colors"
            >
              <X className="w-4 h-4" />
            </button>

            <div className="relative z-10 flex flex-col sm:flex-row items-start gap-4 sm:gap-6">
              <BookCover
                src={book.imageUrl}
                title={book.title}
                author={authorNames}
                className="w-28 h-28 sm:w-48 sm:h-48 rounded-xl shrink-0 border border-white/[0.14] shadow-2xl"
              />

              <div className="min-w-0 flex-1 space-y-3 pt-1">
                {primarySeries && (
                  <button
                    type="button"
                    onClick={() => {
                      onJumpToSeries(primarySeries.name);
                      onClose();
                    }}
                    className="text-xs font-medium text-[#E5A93C] hover:text-[#F5C76B] transition-colors"
                  >
                    {primarySeries.name}
                    {primarySeries.position ? ` · Book ${primarySeries.position}` : ''}
                  </button>
                )}

                <h2 className="font-editorial text-2xl sm:text-3xl font-semibold text-white leading-tight">
                  {book.title}
                </h2>

                {book.subtitle && (
                  <p className="text-sm text-[#B8C2D6] line-clamp-2">{book.subtitle}</p>
                )}

                {/* Friendly At-a-Glance Metadata Row */}
                <div className="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-[#CBD5E1] font-mono tabular-nums pt-0.5">
                  <span className="inline-flex items-center gap-1 text-white font-semibold">
                    <Star className="w-3.5 h-3.5 text-[#E5A93C] fill-[#E5A93C]" />
                    {book.rating ? book.rating.toFixed(2) : '—'}
                  </span>
                  <span className="text-[#8E9BB3]">
                    {formatCompactNumber(book.numRatings)} ratings
                  </span>
                  <span className="text-[#525E75]" aria-hidden="true">
                    ·
                  </span>
                  <span className="inline-flex items-center gap-1">
                    <Clock className="w-3.5 h-3.5 text-[#8E9BB3]" />
                    {formatDuration(book.lengthMinutes)}
                  </span>
                  <span className="text-[#525E75]" aria-hidden="true">
                    ·
                  </span>
                  <span>{formatReleaseYear(book.releaseDate)}</span>
                  <span className="text-[#525E75]" aria-hidden="true">
                    ·
                  </span>
                  <span className="capitalize">{book.bookFormat.replace(/_/g, ' ')}</span>
                </div>

                {/* Friendly Primary Actions + Optional Power-User Deep-Dive */}
                <div className="pt-2 flex flex-wrap items-center gap-2.5">
                  {inLibrary && onStreamBook ? (
                    <motion.button
                      type="button"
                      whileTap={{ scale: 0.97 }}
                      onClick={() => {
                        onStreamBook(book);
                        onClose();
                      }}
                      className="inline-flex items-center gap-2 px-5 py-2.5 rounded-lg bg-[#E5A93C] hover:bg-[#EEB64E] text-[#090C12] text-xs font-bold shadow-lg shadow-[#E5A93C]/20 transition-colors whitespace-nowrap shrink-0"
                    >
                      <Play className="w-4 h-4 fill-current ml-0.5" />
                      <span>Stream Audio</span>
                    </motion.button>
                  ) : onAcquireBook ? (
                    <motion.button
                      type="button"
                      whileTap={{ scale: 0.97 }}
                      onClick={() => {
                        onAcquireBook(book);
                      }}
                      className="inline-flex items-center gap-2 px-5 py-2.5 rounded-lg bg-emerald-500/20 hover:bg-emerald-500/30 border border-emerald-500/40 text-emerald-300 text-xs font-semibold transition-colors whitespace-nowrap shrink-0"
                    >
                      <Download className="w-4 h-4" />
                      <span>Download to Server</span>
                    </motion.button>
                  ) : null}

                  <motion.button
                    type="button"
                    whileTap={{ scale: 0.97 }}
                    onClick={() => onToggleSave(book)}
                    className={`inline-flex items-center gap-2 px-4 py-2.5 rounded-lg text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                      saved
                        ? 'bg-white/[0.15] text-[#E5A93C] border border-[#E5A93C]/40'
                        : 'bg-white/[0.08] hover:bg-white/[0.12] text-white border border-white/[0.1]'
                    }`}
                  >
                    <AnimatePresence mode="wait" initial={false}>
                      <motion.span
                        key={saved ? 'saved' : 'unsaved'}
                        initial={{ opacity: 0, scale: 0.82, filter: 'blur(2px)' }}
                        animate={{ opacity: 1, scale: 1, filter: 'blur(0px)' }}
                        exit={{ opacity: 0, scale: 0.9, filter: 'blur(2px)' }}
                        transition={ICON_SWAP_TRANSITION}
                        className="inline-flex items-center shrink-0"
                      >
                        {saved ? (
                          <BookmarkCheck className="w-4 h-4" />
                        ) : (
                          <Bookmark className="w-4 h-4" />
                        )}
                      </motion.span>
                    </AnimatePresence>
                    <span>{saved ? 'In My List' : 'Add to My List'}</span>
                  </motion.button>

                  <button
                    type="button"
                    onClick={() => {
                      onOpenGraph(book);
                      onClose();
                    }}
                    className="inline-flex items-center gap-2 px-4 py-2.5 rounded-lg bg-white/[0.1] hover:bg-white/[0.16] border border-white/[0.14] text-white text-xs font-medium transition-colors whitespace-nowrap shrink-0"
                  >
                    <GitFork className="w-3.5 h-3.5 text-[#A5B4FC]" />
                    Explore Connections
                  </button>

                  <button
                    type="button"
                    onClick={() => {
                      onOpenFullInspector(book);
                      onClose();
                    }}
                    className="inline-flex items-center gap-2 px-4 py-2.5 rounded-lg bg-transparent hover:bg-white/[0.07] border border-white/[0.12] text-[#CBD5E1] hover:text-white text-xs font-medium transition-colors whitespace-nowrap shrink-0"
                  >
                    <PanelRight className="w-3.5 h-3.5" />
                    Full Metadata & Chapters
                  </button>
                </div>
              </div>
            </div>
          </div>

          {/* Story Synopsis & Credits Split */}
          <div className="px-4 sm:px-8 py-5 sm:py-6 grid grid-cols-1 md:grid-cols-12 gap-6 border-t border-white/[0.07]">
            <div className="md:col-span-8 space-y-2.5">
              <h3 className="text-xs font-semibold text-[#CBD5E1]">About This Story</h3>
              <p className="text-sm text-[#B6C0D4] leading-relaxed whitespace-pre-line line-clamp-6">
                {summary}
              </p>
            </div>

            <div className="md:col-span-4 space-y-3 text-xs">
              <div>
                <p className="text-[#7D8AA3]">Written by</p>
                <p className="text-[#EDF0F7] font-medium mt-0.5">{authorNames}</p>
              </div>

              <div>
                <p className="text-[#7D8AA3]">Narrated by</p>
                <div className="mt-0.5 flex flex-wrap gap-x-2 gap-y-1">
                  {book.narrators.length > 0 ? (
                    book.narrators.map((n, idx) => (
                      <span key={n.name} className="inline-flex items-center gap-2">
                        {idx > 0 && <span className="text-[#525E75]">·</span>}
                        <button
                          type="button"
                          onClick={() => {
                            onJumpToNarrator(n.name);
                            onClose();
                          }}
                          className="text-[#EDF0F7] hover:text-[#E5A93C] underline decoration-white/20 underline-offset-2 inline-flex items-center gap-1"
                        >
                          <User className="w-3 h-3 text-[#8E9BB3]" />
                          {n.name}
                        </button>
                      </span>
                    ))
                  ) : (
                    <span className="text-[#94A0B8]">Uncredited</span>
                  )}
                </div>
              </div>

              {primaryGenres.length > 0 && (
                <div>
                  <p className="text-[#7D8AA3]">Genres</p>
                  <div className="mt-0.5 text-[#CBD5E1]">
                    {primaryGenres.map((genre, idx) => (
                      <span key={genre}>
                        {idx > 0 && <span className="text-[#525E75] mx-1.5">·</span>}
                        <button
                          type="button"
                          onClick={() => {
                            onJumpToGenre(genre);
                            onClose();
                          }}
                          className="hover:text-[#E5A93C] transition-colors"
                        >
                          {genre}
                        </button>
                      </span>
                    ))}
                  </div>
                </div>
              )}

              {book.publisher && (
                <div>
                  <p className="text-[#7D8AA3]">Publisher</p>
                  <p className="text-[#CBD5E1] mt-0.5">{book.publisher}</p>
                </div>
              )}
            </div>
          </div>

          {/* Series Episodes / Volumes List (Netflix Episodes Style) */}
          {seriesBooks.length > 1 && primarySeries && (
            <div className="px-4 sm:px-8 py-5 sm:py-6 border-t border-white/[0.07] space-y-3.5">
              <div className="flex items-center justify-between">
                <h3 className="font-editorial text-lg font-semibold text-white">
                  In the {primarySeries.name} Series
                </h3>
                <button
                  type="button"
                  onClick={() => {
                    onJumpToSeries(primarySeries.name);
                    onClose();
                  }}
                  className="text-xs text-[#E5A93C] hover:text-[#F5C76B]"
                >
                  Open full series page
                </button>
              </div>

              <div className="divide-y divide-white/[0.06] rounded-xl border border-white/[0.07] bg-[#0B0F1A]">
                {seriesBooks.map((item, idx) => {
                  const pos =
                    item.series.find(
                      (s) => s.name.toLowerCase() === primarySeries.name.toLowerCase()
                    )?.position || String(idx + 1);
                  const isCurrent = item.asin === book.asin;
                  return (
                    <button
                      key={item.asin}
                      type="button"
                      onClick={() => onSelectPreview(item)}
                      className={`w-full flex items-center gap-4 px-4 py-3 text-left transition-colors ${
                        isCurrent ? 'bg-[#171F33]' : 'hover:bg-white/[0.04]'
                      }`}
                    >
                      <span className="font-mono text-sm text-[#7D8AA3] w-6 shrink-0 text-center">
                        {pos}
                      </span>
                      <BookCover
                        src={item.imageUrl}
                        title={item.title}
                        author={item.authors[0]?.name}
                        className="w-12 h-12 rounded-md shrink-0"
                      />
                      <div className="min-w-0 flex-1">
                        <p className="text-sm font-medium text-white truncate">
                          {item.title}
                          {isCurrent && (
                            <span className="ml-2 text-[11px] text-[#E5A93C] font-normal">
                              Viewing
                            </span>
                          )}
                        </p>
                        <p className="text-xs text-[#8E9BB3] line-clamp-1 mt-0.5">
                          {item.description || item.summary}
                        </p>
                      </div>
                      <span className="font-mono tabular-nums text-xs text-[#94A0B8] shrink-0">
                        {formatDuration(item.lengthMinutes)}
                      </span>
                    </button>
                  );
                })}
              </div>
            </div>
          )}

          {/* More Like This Visual Poster Grid */}
          {similarBooks.length > 0 && (
            <div className="px-4 sm:px-8 py-5 sm:py-6 border-t border-white/[0.07] space-y-4">
              <h3 className="font-editorial text-lg font-semibold text-white">More Like This</h3>
              <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-3.5 sm:gap-4">
                {similarBooks.map(({ book: simBook, reasons }) => (
                  <button
                    key={simBook.asin}
                    type="button"
                    onClick={() => onSelectPreview(simBook)}
                    className="group text-left rounded-xl border border-white/[0.07] bg-[#121726] hover:bg-[#171E32] hover:border-white/[0.16] p-3 transition-colors space-y-2.5"
                  >
                    <div className="flex items-start gap-3">
                      <BookCover
                        src={simBook.imageUrl}
                        title={simBook.title}
                        author={simBook.authors[0]?.name}
                        className="w-16 h-16 rounded-lg shrink-0"
                      />
                      <div className="min-w-0 flex-1">
                        <p className="text-xs font-semibold text-white line-clamp-2 leading-snug">
                          {simBook.title}
                        </p>
                        <p className="text-[11px] text-[#8E9BB3] truncate mt-0.5">
                          {simBook.authors[0]?.name}
                        </p>
                        <p className="text-[11px] font-mono text-[#E5A93C] mt-1">
                          {simBook.rating ? `${simBook.rating.toFixed(1)}★` : '—'} ·{' '}
                          <span className="text-[#8E9BB3]">
                            {formatDuration(simBook.lengthMinutes)}
                          </span>
                        </p>
                      </div>
                    </div>
                    <p className="text-[11px] text-[#94A0B8] truncate">{reasons[0]}</p>
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
