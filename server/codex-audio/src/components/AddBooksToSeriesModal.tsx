import { useState, useMemo } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  Layers,
  Search,
  Plus,
  Check,
  Loader2,
  BookOpen,
} from 'lucide-react';
import { type KestrelBook, updateKestrelBook } from '../services/kestrelApi';

interface AddBooksToSeriesModalProps {
  seriesName: string;
  existingBooksInSeries: KestrelBook[];
  allBooks: KestrelBook[];
  isOpen: boolean;
  onClose: () => void;
  onSuccess: () => void;
}

export function AddBooksToSeriesModal({
  seriesName,
  existingBooksInSeries,
  allBooks,
  isOpen,
  onClose,
  onSuccess,
}: AddBooksToSeriesModalProps) {
  const [searchQuery, setSearchQuery] = useState('');
  const [isAddingId, setIsAddingId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);

  // Compute next available volume position
  const nextPosition = useMemo(() => {
    let maxPos = 0;
    for (const b of existingBooksInSeries) {
      if (b.seriesPosition && b.seriesPosition > maxPos) {
        maxPos = b.seriesPosition;
      }
    }
    return maxPos > 0 ? maxPos + 1 : existingBooksInSeries.length + 1;
  }, [existingBooksInSeries]);

  const existingIds = useMemo(
    () => new Set(existingBooksInSeries.map((b) => b.id)),
    [existingBooksInSeries]
  );

  const candidateBooks = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    return allBooks
      .filter((b) => !existingIds.has(b.id))
      .filter((b) => {
        if (!q) return true;
        return (
          b.title.toLowerCase().includes(q) ||
          b.author.toLowerCase().includes(q) ||
          (b.series && b.series.toLowerCase().includes(q))
        );
      });
  }, [allBooks, existingIds, searchQuery]);

  async function handleAddBook(book: KestrelBook) {
    setIsAddingId(book.id);
    setError(null);
    try {
      await updateKestrelBook(book.id, {
        series: seriesName,
        seriesPosition: nextPosition,
      });
      onSuccess();
    } catch (err: any) {
      setError(err.message || 'Failed to add book to series');
    } finally {
      setIsAddingId(null);
    }
  }

  if (!isOpen) return null;

  return (
    <AnimatePresence>
      <div className="fixed inset-0 z-50 flex items-center justify-center p-4 sm:p-6 overflow-y-auto">
        {/* Backdrop */}
        <motion.div
          initial={{ opacity: 0 }}
          animate={{ opacity: 1 }}
          exit={{ opacity: 0 }}
          onClick={onClose}
          className="fixed inset-0 bg-black/80 backdrop-blur-md"
        />

        {/* Modal Container */}
        <motion.div
          initial={{ opacity: 0, scale: 0.95, y: 15 }}
          animate={{ opacity: 1, scale: 1, y: 0 }}
          exit={{ opacity: 0, scale: 0.95, y: 15 }}
          transition={{ type: 'spring', damping: 25, stiffness: 300 }}
          className="relative w-full max-w-xl bg-[#0D111D] border border-white/[0.12] rounded-2xl shadow-2xl overflow-hidden z-10 flex flex-col max-h-[85vh]"
        >
          {/* Header */}
          <div className="px-6 py-4 border-b border-white/[0.08] flex items-center justify-between bg-[#111626]">
            <div className="flex items-center gap-2.5">
              <div className="p-2 rounded-lg bg-[#E5A93C]/10 text-[#E5A93C]">
                <Layers className="w-4 h-4" />
              </div>
              <div>
                <h3 className="text-sm font-semibold text-white">
                  Add Audiobooks to "{seriesName}"
                </h3>
                <p className="text-[11px] text-[#8E9BB3]">
                  Select books from your library to add as Volume #{nextPosition}
                </p>
              </div>
            </div>

            <button
              type="button"
              onClick={onClose}
              className="p-1.5 rounded-lg text-[#8E9BB3] hover:text-white hover:bg-white/[0.08] transition-colors"
            >
              <X className="w-4 h-4" />
            </button>
          </div>

          {/* Search Box */}
          <div className="p-4 border-b border-white/[0.06] bg-[#101422]/60">
            <div className="relative">
              <Search className="w-3.5 h-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-[#6B768F]" />
              <input
                type="text"
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                placeholder="Search library titles to add to this series..."
                className="w-full bg-[#0C101A] border border-white/[0.08] rounded-lg pl-8 pr-3 py-2 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C]"
              />
            </div>
          </div>

          {/* Books List */}
          <div className="p-4 overflow-y-auto space-y-2 flex-1">
            {error && (
              <div className="p-3 rounded-lg border border-red-500/20 bg-red-500/10 text-xs text-red-300">
                {error}
              </div>
            )}

            {candidateBooks.length === 0 ? (
              <div className="py-12 text-center text-xs text-[#8E9BB3]">
                No matching audiobooks available to add.
              </div>
            ) : (
              candidateBooks.map((b) => (
                <div
                  key={b.id}
                  className="p-3 rounded-xl border border-white/[0.07] bg-[#101422] hover:border-white/[0.14] transition-colors flex items-center justify-between gap-3"
                >
                  <div className="flex items-center gap-3 min-w-0">
                    <img
                      src={b.coverUrl || `/api/v1/books/${b.id}/cover`}
                      alt=""
                      className="w-11 h-11 rounded-lg object-cover border border-white/[0.1] shrink-0"
                      onError={(e) => {
                        (e.currentTarget as HTMLImageElement).src =
                          '/src/assets/images/collection_reincarnation_1795360420801.jpg';
                      }}
                    />
                    <div className="min-w-0 space-y-0.5">
                      <p className="text-xs font-semibold text-white truncate">
                        {b.title}
                      </p>
                      <p className="text-[11px] text-[#8E9BB3] truncate">{b.author}</p>
                      {b.series ? (
                        <p className="text-[10px] text-[#6B768F] font-mono truncate">
                          Currently in: {b.series} #{b.seriesPosition || 1}
                        </p>
                      ) : (
                        <p className="text-[10px] text-[#5B667E] font-mono">
                          Standalone
                        </p>
                      )}
                    </div>
                  </div>

                  <button
                    type="button"
                    disabled={isAddingId === b.id}
                    onClick={() => handleAddBook(b)}
                    className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#E5A93C] hover:bg-[#F3B749] text-xs font-bold text-[#090C12] transition-colors shadow shrink-0 disabled:opacity-50"
                  >
                    {isAddingId === b.id ? (
                      <Loader2 className="w-3.5 h-3.5 animate-spin" />
                    ) : (
                      <Plus className="w-3.5 h-3.5" />
                    )}
                    <span>Add as #{nextPosition}</span>
                  </button>
                </div>
              ))
            )}
          </div>

          {/* Footer */}
          <div className="px-6 py-3 border-t border-white/[0.08] bg-[#111626] flex items-center justify-end">
            <button
              type="button"
              onClick={onClose}
              className="px-4 py-1.5 rounded-lg bg-white/[0.08] hover:bg-white/[0.14] text-xs font-semibold text-white transition-colors"
            >
              Done
            </button>
          </div>
        </motion.div>
      </div>
    </AnimatePresence>
  );
}
