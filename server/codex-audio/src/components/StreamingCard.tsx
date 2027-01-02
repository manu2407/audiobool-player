import { Bookmark, BookmarkCheck, Star } from 'lucide-react';
import { AnimatePresence, motion } from 'motion/react';
import type { Audiobook } from '../types/audiobook';
import { formatDuration } from '../utils/formatters';
import { ICON_SWAP_TRANSITION, SPRING_SNAPPY } from '../utils/motion';
import { BookCover } from './BookCover';

interface StreamingCardProps {
  book: Audiobook;
  saved?: boolean;
  rank?: number;
  inLibrary?: boolean;
  onOpenPreview: (book: Audiobook) => void;
  onToggleSave?: (book: Audiobook) => void;
}

function BookmarkToggleButton({
  book,
  saved,
  onToggleSave,
}: {
  book: Audiobook;
  saved: boolean;
  onToggleSave: (book: Audiobook) => void;
}) {
  return (
    <motion.button
      type="button"
      whileTap={{ scale: 0.92 }}
      transition={SPRING_SNAPPY}
      onClick={(e) => {
        e.stopPropagation();
        onToggleSave(book);
      }}
      aria-label={saved ? `Remove ${book.title} from My List` : `Add ${book.title} to My List`}
      className={`absolute top-2.5 right-2.5 p-1.5 rounded-full backdrop-blur-md transition-[opacity,background-color,color] duration-150 ${
        saved
          ? 'bg-[#090C12]/85 text-[#E5A93C] ring-1 ring-[#E5A93C]/50 opacity-100'
          : 'bg-[#090C12]/70 text-white/90 opacity-0 group-hover:opacity-100 focus:opacity-100 hover:bg-[#090C12]/95'
      }`}
    >
      <AnimatePresence mode="wait" initial={false}>
        <motion.span
          key={saved ? 'saved' : 'unsaved'}
          initial={{ opacity: 0, scale: 0.82, filter: 'blur(3px)' }}
          animate={{ opacity: 1, scale: 1, filter: 'blur(0px)' }}
          exit={{ opacity: 0, scale: 0.9, filter: 'blur(2px)' }}
          transition={ICON_SWAP_TRANSITION}
          className="block"
        >
          {saved ? <BookmarkCheck className="w-3.5 h-3.5" /> : <Bookmark className="w-3.5 h-3.5" />}
        </motion.span>
      </AnimatePresence>
    </motion.button>
  );
}

export function StreamingCard({
  book,
  saved = false,
  rank,
  inLibrary = false,
  onOpenPreview,
  onToggleSave,
}: StreamingCardProps) {
  const authorLabel = book.authors.map((a) => a.name).join(', ') || 'Unknown Author';
  const narratorLabel = book.narrators[0]?.name;
  const seriesRef = book.series[0];

  // Netflix-style Top 10 card with zero-bounce hover lift and tactile press
  if (rank !== undefined) {
    return (
      <motion.div
        whileHover={{ y: -4 }}
        whileTap={{ scale: 0.98 }}
        transition={SPRING_SNAPPY}
        className="group relative flex flex-col shrink-0 snap-start w-[204px] sm:w-[242px]"
      >
        <div className="relative flex items-end pl-1">
          <span
            aria-hidden="true"
            className="font-editorial font-bold text-[84px] sm:text-[104px] leading-[0.8] select-none w-[48px] sm:w-[62px] text-right pr-1 -mr-3 z-0 text-transparent bg-clip-text bg-gradient-to-b from-white/35 via-white/16 to-white/[0.04] transition-transform duration-200 ease-[var(--ease-out-expo)] group-hover:scale-105"
            style={{ WebkitTextStroke: '1px rgba(255,255,255,0.24)' }}
          >
            {rank}
          </span>

          <div className="relative z-10 w-[152px] sm:w-[178px] shrink-0">
            <button
              type="button"
              onClick={() => onOpenPreview(book)}
              aria-label={`#${rank} ${book.title} by ${authorLabel}`}
              className="w-full block text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#E5A93C] rounded-xl"
            >
              <div className="relative aspect-square rounded-xl overflow-hidden border border-white/[0.12] group-hover:border-[#E5A93C]/40 shadow-xl bg-[#121622] transition-colors duration-200">
                <BookCover
                  src={book.imageUrl}
                  title={book.title}
                  author={authorLabel}
                  className="w-full h-full"
                />
                {inLibrary && (
                  <span className="absolute top-2 left-2 z-20 px-2 py-0.5 rounded-full text-[10px] font-semibold bg-emerald-500/90 text-white shadow-md flex items-center gap-1">
                    <span className="w-1.5 h-1.5 rounded-full bg-white animate-pulse" />
                    In Library
                  </span>
                )}
                <div className="absolute inset-x-0 bottom-0 p-2.5 bg-gradient-to-t from-[#090C12]/95 via-[#090C12]/65 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-200">
                  <p className="text-[11px] text-[#E2E8F0] truncate">
                    {narratorLabel ? `Narrated by ${narratorLabel}` : formatDuration(book.lengthMinutes)}
                  </p>
                </div>
              </div>
            </button>

            {onToggleSave && (
              <BookmarkToggleButton book={book} saved={saved} onToggleSave={onToggleSave} />
            )}
          </div>
        </div>

        <button
          type="button"
          onClick={() => onOpenPreview(book)}
          className="mt-2.5 pl-[42px] sm:pl-[54px] pr-0.5 text-left space-y-0.5 focus-visible:outline-none focus-visible:text-white"
        >
          <h3 className="text-sm font-medium text-[#F3F5FA] truncate group-hover:text-white">
            {book.title}
          </h3>
          <p className="text-xs text-[#8E9BB3] truncate">{authorLabel}</p>
          <div className="flex items-center gap-1.5 text-[11px] text-[#94A0B8] font-mono tabular-nums pt-0.5">
            <Star className="w-3 h-3 text-[#E5A93C] fill-[#E5A93C] shrink-0" />
            <span className="text-[#EDF0F7]">{book.rating ? book.rating.toFixed(1) : '—'}</span>
            <span aria-hidden="true">·</span>
            <span>{formatDuration(book.lengthMinutes)}</span>
          </div>
        </button>
      </motion.div>
    );
  }

  // Standard Streaming Poster Tile with restrained lift & press
  return (
    <motion.div
      whileHover={{ y: -4 }}
      whileTap={{ scale: 0.98 }}
      transition={SPRING_SNAPPY}
      className="group relative flex flex-col"
    >
      <button
        type="button"
        onClick={() => onOpenPreview(book)}
        className="w-full text-left focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#E5A93C] rounded-xl"
      >
        <div className="relative aspect-square rounded-xl overflow-hidden border border-white/[0.08] bg-[#121622] transition-[border-color,box-shadow] duration-200 ease-[var(--ease-out-expo)] group-hover:border-white/[0.24] group-hover:shadow-2xl">
          <BookCover
            src={book.imageUrl}
            title={book.title}
            author={authorLabel}
            className="w-full h-full"
          />

          {inLibrary && (
            <span className="absolute top-2.5 left-2.5 z-20 px-2 py-0.5 rounded-full text-[10px] font-semibold bg-emerald-500/90 text-white shadow-md flex items-center gap-1">
              <span className="w-1.5 h-1.5 rounded-full bg-white animate-pulse" />
              In Library
            </span>
          )}

          {/* Smooth hover preview scrim */}
          <div className="absolute inset-0 bg-gradient-to-t from-[#090C12]/95 via-[#090C12]/35 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-200 flex flex-col justify-end p-3">
            {seriesRef && (
              <p className="text-[11px] text-[#E5A93C] font-medium truncate">
                {seriesRef.name}
                {seriesRef.position ? ` · Book ${seriesRef.position}` : ''}
              </p>
            )}
            <p className="text-[11px] text-[#D5DDF0] line-clamp-2 leading-snug mt-0.5">
              {book.description || book.summary}
            </p>
            {narratorLabel && (
              <p className="text-[11px] text-[#94A0B8] truncate mt-1">
                Voice: {narratorLabel}
              </p>
            )}
          </div>
        </div>

        <div className="mt-2.5 px-0.5 space-y-0.5">
          <h3 className="text-sm font-medium text-[#F3F5FA] leading-snug line-clamp-1 group-hover:text-white">
            {book.title}
          </h3>
          <p className="text-xs text-[#8E9BB3] truncate">{authorLabel}</p>
          <div className="flex items-center justify-between gap-2 pt-0.5 text-[11px] text-[#94A0B8] font-mono tabular-nums">
            <span className="inline-flex items-center gap-1 text-[#EDF0F7]">
              <Star className="w-3 h-3 text-[#E5A93C] fill-[#E5A93C] shrink-0" />
              {book.rating ? book.rating.toFixed(1) : '—'}
            </span>
            <span className="text-[#7D8AA3] whitespace-nowrap">
              {formatDuration(book.lengthMinutes)}
            </span>
          </div>
        </div>
      </button>

      {onToggleSave && (
        <BookmarkToggleButton book={book} saved={saved} onToggleSave={onToggleSave} />
      )}
    </motion.div>
  );
}
