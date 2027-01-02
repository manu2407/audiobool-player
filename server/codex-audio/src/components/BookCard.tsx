import { Bookmark, BookmarkCheck, GitFork } from 'lucide-react';
import type { Audiobook } from '../types/audiobook';
import {
  formatCompactNumber,
  formatDuration,
  formatReleaseYear,
  getPrimaryGenres,
} from '../utils/formatters';
import { BookCover } from './BookCover';

export type BookCardVariant = 'poster' | 'landscape' | 'compact' | 'detailed';

interface BookCardProps {
  book: Audiobook;
  variant?: BookCardVariant;
  selected?: boolean;
  saved?: boolean;
  bayesianScore?: number;
  onSelect: (book: Audiobook) => void;
  onToggleSave?: (book: Audiobook) => void;
  onOpenGraph?: (book: Audiobook) => void;
}

export function BookCard({
  book,
  variant = 'poster',
  selected = false,
  saved = false,
  bayesianScore,
  onSelect,
  onToggleSave,
  onOpenGraph,
}: BookCardProps) {
  const authorLabel = book.authors.map((a) => a.name).join(', ') || 'Unknown Author';
  const narratorLabel = book.narrators.map((n) => n.name).join(', ') || 'Uncredited';
  const primaryGenres = getPrimaryGenres(book).slice(0, 2);
  const seriesRef = book.series[0];

  if (variant === 'compact') {
    return (
      <button
        type="button"
        onClick={() => onSelect(book)}
        className={`group w-full text-left flex items-center gap-3 p-2.5 rounded-lg border transition-colors duration-150 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#818CF8] ${
          selected
            ? 'bg-[#192036]/90 border-[#6366F1]/55 backdrop-blur-md'
            : 'bg-[#0C101B]/82 border-white/[0.08] hover:bg-[#151C2D]/90 hover:border-white/[0.15] backdrop-blur-md'
        }`}
      >
        <BookCover
          src={book.imageUrl}
          title={book.title}
          author={authorLabel}
          className="w-12 h-12 rounded-md shrink-0"
        />
        <div className="min-w-0 flex-1">
          <div className="text-sm font-medium text-[#EDF0F7] truncate group-hover:text-white">
            {book.title}
          </div>
          <div className="text-xs text-[#94A0B8] truncate">{authorLabel}</div>
          <div className="mt-0.5 flex items-center gap-1.5 text-[11px] text-[#7D8AA3] font-mono tabular-nums">
            <span className="text-[#E5A93C]">{book.rating ? book.rating.toFixed(2) : '—'}</span>
            <span aria-hidden="true">·</span>
            <span>{formatCompactNumber(book.numRatings)}</span>
            <span aria-hidden="true">·</span>
            <span>{formatDuration(book.lengthMinutes)}</span>
          </div>
        </div>
      </button>
    );
  }

  if (variant === 'landscape') {
    return (
      <div
        className={`group relative flex items-stretch gap-4 p-3.5 rounded-xl border transition-colors duration-150 ${
          selected
            ? 'bg-[#181F34] border-[#6366F1]/60'
            : 'bg-[#111521]/90 border-white/[0.07] hover:bg-[#151B2B] hover:border-white/[0.14]'
        }`}
      >
        <button
          type="button"
          onClick={() => onSelect(book)}
          className="flex items-start gap-4 text-left flex-1 min-w-0 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#818CF8] rounded-lg"
        >
          <BookCover
            src={book.imageUrl}
            title={book.title}
            author={authorLabel}
            className="w-24 h-24 rounded-lg shrink-0"
          />
          <div className="min-w-0 flex-1 flex flex-col justify-between h-full">
            <div>
              {seriesRef && (
                <p className="text-[11px] text-[#A5B4FC] truncate mb-0.5">
                  {seriesRef.name}
                  {seriesRef.position ? ` · Book ${seriesRef.position}` : ''}
                </p>
              )}
              <h3 className="text-sm font-semibold text-[#F3F5FA] line-clamp-1 group-hover:text-white">
                {book.title}
              </h3>
              <p className="text-xs text-[#94A0B8] truncate mt-0.5">{authorLabel}</p>
              <p className="text-[11px] text-[#7D8AA3] truncate mt-0.5">
                Narrated by {narratorLabel}
              </p>
            </div>
            <div className="mt-2 flex items-center gap-2 text-xs text-[#94A0B8] font-mono tabular-nums">
              <span className="text-[#E5A93C] font-medium">
                {book.rating ? `${book.rating.toFixed(2)}★` : '—'}
              </span>
              <span aria-hidden="true">·</span>
              <span>{formatCompactNumber(book.numRatings)} ratings</span>
              <span aria-hidden="true">·</span>
              <span>{formatDuration(book.lengthMinutes)}</span>
            </div>
          </div>
        </button>
      </div>
    );
  }

  if (variant === 'detailed') {
    return (
      <div
        className={`group flex items-start gap-4 p-4 rounded-xl border transition-colors duration-150 ${
          selected
            ? 'bg-[#171E32] border-[#6366F1]/60'
            : 'bg-[#111521]/85 border-white/[0.07] hover:bg-[#151B2A] hover:border-white/[0.13]'
        }`}
      >
        <button
          type="button"
          onClick={() => onSelect(book)}
          className="shrink-0 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#818CF8]"
          aria-label={`Inspect ${book.title}`}
        >
          <BookCover
            src={book.imageUrl}
            title={book.title}
            author={authorLabel}
            className="w-24 h-24 rounded-lg"
          />
        </button>

        <div className="min-w-0 flex-1">
          <div className="flex items-start justify-between gap-4">
            <button
              type="button"
              onClick={() => onSelect(book)}
              className="text-left min-w-0 flex-1 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#818CF8] rounded"
            >
              <div className="flex items-center gap-2 text-xs text-[#94A0B8] mb-0.5">
                {seriesRef ? (
                  <span className="text-[#A5B4FC] truncate">
                    {seriesRef.name}
                    {seriesRef.position ? ` #${seriesRef.position}` : ''}
                  </span>
                ) : (
                  <span>Standalone Edition</span>
                )}
                <span aria-hidden="true">·</span>
                <span className="font-mono">{formatReleaseYear(book.releaseDate)}</span>
                <span aria-hidden="true">·</span>
                <span className="font-mono">{book.asin}</span>
              </div>
              <h3 className="text-base font-semibold text-[#F3F5FA] group-hover:text-white truncate">
                {book.title}
              </h3>
              <p className="text-xs text-[#B6C0D4] mt-0.5 truncate">
                {authorLabel}
                <span className="text-[#64708A] mx-1.5" aria-hidden="true">
                  /
                </span>
                <span className="text-[#94A0B8]">Voice: {narratorLabel}</span>
              </p>
            </button>

            <div className="flex items-center gap-1.5 shrink-0">
              {onOpenGraph && (
                <button
                  type="button"
                  onClick={() => onOpenGraph(book)}
                  aria-label={`Explore relationships for ${book.title}`}
                  className="p-2 rounded-lg text-[#94A0B8] hover:text-[#EDF0F7] hover:bg-white/[0.06] transition-colors"
                  title="Explore in Relationship Graph"
                >
                  <GitFork className="w-4 h-4" />
                </button>
              )}
              {onToggleSave && (
                <button
                  type="button"
                  onClick={() => onToggleSave(book)}
                  aria-label={saved ? `Remove ${book.title} from watchlist` : `Save ${book.title} to watchlist`}
                  className={`p-2 rounded-lg transition-colors ${
                    saved
                      ? 'text-[#E5A93C] bg-[#E5A93C]/10 hover:bg-[#E5A93C]/15'
                      : 'text-[#94A0B8] hover:text-[#EDF0F7] hover:bg-white/[0.06]'
                  }`}
                >
                  {saved ? <BookmarkCheck className="w-4 h-4" /> : <Bookmark className="w-4 h-4" />}
                </button>
              )}
            </div>
          </div>

          <p className="mt-2 text-xs text-[#8E9BB3] line-clamp-2 leading-relaxed">
            {book.description || book.summary}
          </p>

          <div className="mt-2.5 flex flex-wrap items-center justify-between gap-3 text-xs">
            <div className="flex items-center gap-2 text-[#94A0B8] truncate">
              {primaryGenres.map((genre, idx) => (
                <span key={genre} className="flex items-center gap-2">
                  {idx > 0 && <span aria-hidden="true">·</span>}
                  <span>{genre}</span>
                </span>
              ))}
              {book.whisperSync && (
                <>
                  <span aria-hidden="true">·</span>
                  <span className="text-[#A5B4FC]">Whispersync</span>
                </>
              )}
              {book.hasPdf && (
                <>
                  <span aria-hidden="true">·</span>
                  <span>PDF Companion</span>
                </>
              )}
            </div>

            <div className="flex items-center gap-3 font-mono tabular-nums text-xs shrink-0">
              {bayesianScore !== undefined && (
                <span className="text-[#E5A93C]" title="Bayesian quality-adjusted score">
                  Q {bayesianScore.toFixed(2)}
                </span>
              )}
              <span className="text-[#EDF0F7]">
                {book.rating ? `${book.rating.toFixed(2)}★` : '—'}
              </span>
              <span className="text-[#94A0B8]">{formatCompactNumber(book.numRatings)}</span>
              <span className="text-[#94A0B8]">{formatDuration(book.lengthMinutes)}</span>
            </div>
          </div>
        </div>
      </div>
    );
  }

  // Default: 'poster' variant (Cinematic Discovery & Explore Grid)
  return (
    <div
      className={`group relative flex flex-col rounded-xl border transition-all duration-200 ${
        selected
          ? 'bg-[#171F33] border-[#6366F1]/65'
          : 'bg-[#111521]/85 border-white/[0.07] hover:bg-[#161C2C] hover:border-white/[0.15]'
      }`}
    >
      <button
        type="button"
        onClick={() => onSelect(book)}
        className="text-left flex flex-col flex-1 p-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-[#818CF8] rounded-xl"
      >
        <div className="relative w-full aspect-square rounded-lg overflow-hidden mb-3">
          <BookCover
            src={book.imageUrl}
            title={book.title}
            author={authorLabel}
            className="w-full h-full"
          />
          {/* Subtle hover preview metadata overlay */}
          <div className="absolute inset-x-0 bottom-0 p-2.5 bg-gradient-to-t from-[#090C12]/95 via-[#090C12]/70 to-transparent opacity-0 group-hover:opacity-100 transition-opacity duration-150">
            <div className="flex items-center justify-between text-[11px] font-mono tabular-nums text-[#EDF0F7]">
              <span>{formatDuration(book.lengthMinutes)}</span>
              <span>{formatReleaseYear(book.releaseDate)}</span>
            </div>
            <p className="text-[11px] text-[#B6C0D4] truncate mt-0.5">
              Voice: {narratorLabel}
            </p>
          </div>
        </div>

        <div className="flex-1 flex flex-col">
          {seriesRef && (
            <p className="text-[11px] text-[#A5B4FC] truncate mb-0.5">
              {seriesRef.name}
              {seriesRef.position ? ` #${seriesRef.position}` : ''}
            </p>
          )}
          <h3 className="text-sm font-semibold text-[#F3F5FA] leading-snug line-clamp-2 group-hover:text-white">
            {book.title}
          </h3>
          <p className="text-xs text-[#94A0B8] truncate mt-1">{authorLabel}</p>

          <div className="mt-auto pt-2.5 flex items-center justify-between gap-1.5 text-[11px] font-mono tabular-nums min-w-0">
            <div className="flex items-center gap-1 min-w-0 truncate">
              <span className="text-[#E5A93C] font-medium shrink-0">
                {book.rating ? book.rating.toFixed(2) : '—'}
              </span>
              <span className="text-[#64708A]" aria-hidden="true">
                ·
              </span>
              <span className="text-[#8E9BB3] truncate">{formatCompactNumber(book.numRatings)}</span>
            </div>
            <span className="text-[#7D8AA3] whitespace-nowrap shrink-0">
              {formatDuration(book.lengthMinutes)}
            </span>
          </div>

          {primaryGenres.length > 0 && (
            <p className="mt-1 text-[11px] text-[#73809A] truncate">
              {primaryGenres.join(' · ')}
            </p>
          )}
        </div>
      </button>

      {onToggleSave && (
        <button
          type="button"
          onClick={(e) => {
            e.stopPropagation();
            onToggleSave(book);
          }}
          aria-label={saved ? `Remove ${book.title} from watchlist` : `Save ${book.title} to watchlist`}
          className={`absolute top-4.5 right-4.5 p-1.5 rounded-md backdrop-blur-md transition-opacity duration-150 ${
            saved
              ? 'bg-[#090C12]/80 text-[#E5A93C] opacity-100'
              : 'bg-[#090C12]/75 text-[#CBD5E1] opacity-0 group-hover:opacity-100 focus:opacity-100 hover:text-white'
          }`}
        >
          {saved ? <BookmarkCheck className="w-3.5 h-3.5" /> : <Bookmark className="w-3.5 h-3.5" />}
        </button>
      )}
    </div>
  );
}
