import { useEffect, useMemo, useRef, useState } from 'react';
import { AnimatePresence, motion } from 'motion/react';
import { ArrowRight, Compass, Database, GitFork, Layers, Loader2, Search, Trophy, X } from 'lucide-react';
import type { Audiobook, DestinationId } from '../types/audiobook';
import { searchLibexLive } from '../services/libexApi';
import { formatDuration } from '../utils/formatters';
import { BACKDROP_EXIT, COMMAND_ENTER, COMMAND_EXIT } from '../utils/motion';
import { BookCover } from './BookCover';

interface CommandPaletteProps {
  open: boolean;
  catalog: Audiobook[];
  onClose: () => void;
  onSelectBook: (book: Audiobook) => void;
  onNavigate: (dest: DestinationId) => void;
  onRunExploreQuery: (query: string) => void;
  onMergeLiveBooks: (books: Audiobook[]) => void;
}

const DESTINATIONS: Array<{ id: DestinationId; label: string; hint: string }> = [
  { id: 'discover', label: 'Discover', hint: 'Curated editorial homepage' },
  { id: 'explore', label: 'Explore', hint: 'Multi-dimensional search & filters' },
  { id: 'library', label: 'My Library', hint: 'Audiobooks downloaded on your server' },
  { id: 'downloads', label: 'Downloader', hint: 'Active torrents & magnet downloader' },
  { id: 'collections', label: 'Collections', hint: 'Editorial & personal saved shelves' },
  { id: 'rankings', label: 'Rankings', hint: 'Bayesian & dimensional leaderboards' },
  { id: 'relationships', label: 'Relationships', hint: 'Interactive metadata node graph' },
  { id: 'catalogue', label: 'Catalogue', hint: 'High-density metadata table' },
];

export function CommandPalette({
  open,
  catalog,
  onClose,
  onSelectBook,
  onNavigate,
  onRunExploreQuery,
  onMergeLiveBooks,
}: CommandPaletteProps) {
  const [query, setQuery] = useState('');
  const [liveResults, setLiveResults] = useState<Audiobook[]>([]);
  const [liveLoading, setLiveLoading] = useState(false);
  const inputRef = useRef<HTMLInputElement>(null);

  useEffect(() => {
    if (open) {
      setQuery('');
      setLiveResults([]);
      setTimeout(() => inputRef.current?.focus(), 20);
    }
  }, [open]);

  useEffect(() => {
    if (!open) return;
    function onKey(e: KeyboardEvent) {
      if (e.key === 'Escape') onClose();
    }
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [open, onClose]);

  const localMatches = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) return catalog.slice(0, 6);
    return catalog
      .filter((b) => {
        const hay = `${b.title} ${b.authors.map((a) => a.name).join(' ')} ${b.narrators
          .map((n) => n.name)
          .join(' ')} ${b.series.map((s) => s.name).join(' ')}`.toLowerCase();
        return hay.includes(q);
      })
      .slice(0, 6);
  }, [catalog, query]);

  async function handleLiveFetch() {
    const trimmed = query.trim();
    if (!trimmed) return;
    setLiveLoading(true);
    try {
      const books = await searchLibexLive({ q: trimmed, limit: 8 });
      setLiveResults(books);
      if (books.length > 0) onMergeLiveBooks(books);
    } catch {
      setLiveResults([]);
    } finally {
      setLiveLoading(false);
    }
  }

  const displayedBooks = liveResults.length > 0 ? liveResults : localMatches;

  return (
    <AnimatePresence>
      {open && (
        <motion.div
          key="command-palette-backdrop"
          initial={{ opacity: 0 }}
          animate={{ opacity: 1, transition: COMMAND_ENTER }}
          exit={{ opacity: 0, transition: BACKDROP_EXIT }}
          className="fixed inset-0 z-50 flex items-start justify-center pt-[11vh] px-4 bg-[#05070C]/75 backdrop-blur-sm"
          role="dialog"
          aria-modal="true"
          aria-label="Universal Command Search"
          onClick={onClose}
        >
          <motion.div
            key="command-palette-surface"
            initial={{ opacity: 0, scale: 0.98, y: -6 }}
            animate={{ opacity: 1, scale: 1, y: 0, transition: COMMAND_ENTER }}
            exit={{ opacity: 0, scale: 0.99, y: -3, transition: COMMAND_EXIT }}
            className="w-full max-w-2xl rounded-2xl border border-white/[0.12] bg-[#101522]/95 backdrop-blur-2xl shadow-2xl overflow-hidden origin-top"
            onClick={(e) => e.stopPropagation()}
          >
        {/* Input Row */}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            if (query.trim()) {
              onRunExploreQuery(query.trim());
              onClose();
            }
          }}
          className="flex items-center gap-3 px-4 py-3.5 border-b border-white/[0.08]"
        >
          <Search className="w-4 h-4 text-[#818CF8] shrink-0" />
          <input
            ref={inputRef}
            type="text"
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              if (liveResults.length > 0) setLiveResults([]);
            }}
            placeholder="Search titles, authors, narrators, series, or jump to workspace..."
            aria-label="Universal search input"
            className="flex-1 bg-transparent text-sm text-[#F3F5FA] placeholder-[#6B768F] focus:outline-none"
          />
          {query.trim() && (
            <button
              type="button"
              onClick={handleLiveFetch}
              disabled={liveLoading}
              className="px-2.5 py-1 rounded-md bg-[#6366F1]/20 hover:bg-[#6366F1]/30 text-[#C7D2FE] text-xs font-medium transition-colors whitespace-nowrap shrink-0 inline-flex items-center gap-1.5"
            >
              {liveLoading && <Loader2 className="w-3 h-3 animate-spin" />}
              Query LibexDB Live
            </button>
          )}
          <button
            type="button"
            onClick={onClose}
            aria-label="Close command search"
            className="p-1 text-[#7D8AA3] hover:text-white rounded"
          >
            <X className="w-4 h-4" />
          </button>
        </form>

        <div className="max-h-[62vh] overflow-y-auto divide-y divide-white/[0.06]">
          {/* Books Section */}
          <div className="p-3">
            <div className="flex items-center justify-between px-2 pb-2 text-[11px] text-[#7D8AA3]">
              <span>
                {liveResults.length > 0
                  ? `Live LibexDB Matches (${liveResults.length})`
                  : query.trim()
                  ? `Indexed Catalogue Matches (${displayedBooks.length})`
                  : 'Featured Audiobooks'}
              </span>
              {query.trim() && (
                <button
                  type="button"
                  onClick={() => {
                    onRunExploreQuery(query.trim());
                    onClose();
                  }}
                  className="text-[#A5B4FC] hover:text-[#C7D2FE] inline-flex items-center gap-1"
                >
                  Open in Explore
                  <ArrowRight className="w-3 h-3" />
                </button>
              )}
            </div>

            {displayedBooks.length > 0 ? (
              <div className="space-y-1">
                {displayedBooks.map((book) => (
                  <button
                    key={book.asin}
                    type="button"
                    onClick={() => {
                      onSelectBook(book);
                      onClose();
                    }}
                    className="w-full flex items-center gap-3 px-2.5 py-2 rounded-lg text-left hover:bg-white/[0.06] transition-colors"
                  >
                    <BookCover
                      src={book.imageUrl}
                      title={book.title}
                      author={book.authors[0]?.name}
                      className="w-9 h-9 rounded shrink-0"
                    />
                    <div className="min-w-0 flex-1">
                      <p className="text-sm font-medium text-[#EDF0F7] truncate">{book.title}</p>
                      <p className="text-xs text-[#8E9BB3] truncate">
                        {book.authors.map((a) => a.name).join(', ')}
                        {book.narrators[0] ? ` · Voice: ${book.narrators[0].name}` : ''}
                      </p>
                    </div>
                    <div className="text-right font-mono tabular-nums text-xs shrink-0">
                      <span className="text-[#E5A93C]">
                        {book.rating ? book.rating.toFixed(2) : '—'}
                      </span>
                      <span className="text-[#64708A] mx-1.5">·</span>
                      <span className="text-[#8E9BB3]">{formatDuration(book.lengthMinutes)}</span>
                    </div>
                  </button>
                ))}
              </div>
            ) : (
              <div className="px-3 py-6 text-center text-xs text-[#8E9BB3]">
                No local matches for &ldquo;{query}&rdquo;. Click &ldquo;Query LibexDB Live&rdquo; to search all 4.3M+ audiobooks.
              </div>
            )}
          </div>

          {/* Destinations Section */}
          <div className="p-3">
            <p className="px-2 pb-2 text-[11px] text-[#7D8AA3]">Jump to Destination</p>
            <div className="grid grid-cols-2 sm:grid-cols-3 gap-1.5">
              {DESTINATIONS.map((dest) => {
                const Icon =
                  dest.id === 'discover'
                    ? Compass
                    : dest.id === 'explore'
                    ? Search
                    : dest.id === 'collections'
                    ? Layers
                    : dest.id === 'rankings'
                    ? Trophy
                    : dest.id === 'relationships'
                    ? GitFork
                    : Database;
                return (
                  <button
                    key={dest.id}
                    type="button"
                    onClick={() => {
                      onNavigate(dest.id);
                      onClose();
                    }}
                    className="flex items-center gap-2.5 px-3 py-2 rounded-lg text-left hover:bg-white/[0.06] transition-colors"
                  >
                    <Icon className="w-3.5 h-3.5 text-[#818CF8] shrink-0" />
                    <div className="min-w-0">
                      <p className="text-xs font-medium text-[#EDF0F7]">{dest.label}</p>
                      <p className="text-[11px] text-[#7D8AA3] truncate">{dest.hint}</p>
                    </div>
                  </button>
                );
              })}
            </div>
          </div>
        </div>
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>
  );
}
