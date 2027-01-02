import { useMemo, useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  ArrowLeft,
  BookOpen,
  Check,
  CheckCheck,
  CheckCircle2,
  Clock,
  Edit3,
  Folder,
  HardDrive,
  Layers,
  LayoutGrid,
  Loader2,
  Play,
  Plus,
  RotateCcw,
  Search,
  ShieldCheck,
  Sparkles,
  X,
} from 'lucide-react';
import type { KestrelBook } from '../services/kestrelApi';
import {
  checkSeries,
  readPlaybackStateMap,
  rescanKestrelLibrary,
  searchLibexForBook,
  updateKestrelBook,
} from '../services/kestrelApi';
import { formatDuration } from '../utils/formatters';
import { SeriesCollectionModal } from '../components/SeriesCollectionModal';
import { AddBooksToSeriesModal } from '../components/AddBooksToSeriesModal';

interface LibraryViewProps {
  books: KestrelBook[];
  onPlayBook: (book: KestrelBook) => void;
  onRefreshLibrary: () => void;
}

export interface ParsedSeriesInfo {
  seriesName: string | null;
  position: number | null;
  displayTitle: string;
}

export function parseBookSeries(b: KestrelBook): ParsedSeriesInfo {
  const title = b.title.trim();
  const rawSeries = (b.series || '').trim();

  // 1. If series is explicitly set in database, prioritize it!
  if (rawSeries) {
    return {
      seriesName: rawSeries,
      position:
        b.seriesPosition !== undefined && b.seriesPosition !== null
          ? b.seriesPosition
          : null,
      displayTitle: title,
    };
  }

  const lower = title.toLowerCase();

  // 2. Cradle Series by Will Wight
  if (lower.includes('cradle')) {
    const m = title.match(/(?:Book|Volume|Vol\.?)\s*(\d+)/i);
    let pos = m ? parseInt(m[1], 10) : null;
    if (!pos) {
      if (lower.startsWith('unsouled')) pos = 1;
      else if (lower.startsWith('soulsmith')) pos = 2;
      else if (lower.startsWith('blackflame')) pos = 3;
      else if (lower.startsWith('skysworn')) pos = 4;
      else if (lower.startsWith('ghostwater')) pos = 5;
      else if (lower.startsWith('underlord')) pos = 6;
      else if (lower.startsWith('uncrowned')) pos = 7;
      else if (lower.startsWith('wintersteel')) pos = 8;
      else if (lower.startsWith('bloodline')) pos = 9;
      else if (lower.startsWith('reaper')) pos = 10;
      else if (lower.startsWith('dreadgod')) pos = 11;
      else if (lower.startsWith('waybound')) pos = 12;
    }
    const cleanTitle = title.replace(/[:\-]\s*Cradle.*$/i, '').trim();
    return {
      seriesName: 'Cradle',
      position: pos,
      displayTitle: cleanTitle || title,
    };
  }

  // 3. He Who Fights with Monsters by Shirtaloon / Travis Deverell
  if (lower.includes('he who fights with monsters')) {
    const m = title.match(/(?:Book|Volume|Vol\.?)\s*(\d+)/i) || title.match(/(\d+)(?::.*)?$/);
    const pos = m ? parseInt(m[1], 10) : null;
    return {
      seriesName: 'He Who Fights with Monsters',
      position: pos,
      displayTitle: pos ? `Book ${pos < 10 ? '0' + pos : pos}` : title,
    };
  }

  // 4. The Stubborn Skill-Grinder in a Time Loop
  if (lower.includes('stubborn skill-grinder')) {
    const m = title.match(/(\d+)(?::.*)?$/);
    const pos = m ? parseInt(m[1], 10) : null;
    return {
      seriesName: 'The Stubborn Skill-Grinder in a Time Loop',
      position: pos,
      displayTitle: pos ? `Book ${pos}` : title,
    };
  }

  return {
    seriesName: null,
    position: null,
    displayTitle: title,
  };
}

interface SeriesGroup {
  name: string;
  author: string;
  books: Array<{ book: KestrelBook; position: number | null; displayTitle: string }>;
  totalDurationSec: number;
  coverUrl?: string;
  completedCount: number;
}

export function LibraryView({ books, onPlayBook, onRefreshLibrary }: LibraryViewProps) {
  const [viewMode, setViewMode] = useState<'series' | 'all'>('series');
  const [selectedSeriesName, setSelectedSeriesName] = useState<string | null>(null);
  const [searchQuery, setSearchQuery] = useState('');
  const [sortKey, setSortKey] = useState<'title' | 'author' | 'duration' | 'added'>('added');
  const [rescanning, setRescanning] = useState(false);

  // Editor Modal states
  const [editingBook, setEditingBook] = useState<KestrelBook | null>(null);
  const [isAddBooksOpen, setIsAddBooksOpen] = useState(false);

  // Batch Auto-Structuring states
  const [isAutoStructuring, setIsAutoStructuring] = useState(false);
  const [autoStructureProgress, setAutoStructureProgress] = useState<{
    current: number;
    total: number;
    title: string;
    foundSeries: number;
    skippedChecked: number;
  } | null>(null);
  const [autoStructureResult, setAutoStructureResult] = useState<{
    total: number;
    updated: number;
    skipped: number;
    message: string;
  } | null>(null);

  const playbackMap = useMemo(() => readPlaybackStateMap(), [books]);

  // Total books checked & locked with Check Authority
  const totalChecked = useMemo(() => {
    return books.filter((b) => Boolean(b.isChecked)).length;
  }, [books]);

  // Books with saved progress
  const continueListening = useMemo(() => {
    const list: Array<{ book: KestrelBook; positionSec: number; pct: number }> = [];
    for (const b of books) {
      const saved = playbackMap[b.id];
      if (saved && saved.positionSec > 1) {
        const pct = Math.min(
          100,
          Math.round((saved.positionSec / (b.durationSec || 1)) * 100)
        );
        list.push({ book: b, positionSec: saved.positionSec, pct });
      }
    }
    return list.sort((a, b) => b.positionSec - a.positionSec);
  }, [books, playbackMap]);

  // Filter & sort for flat "all" mode
  const filteredBooks = useMemo(() => {
    const q = searchQuery.trim().toLowerCase();
    const filtered = books.filter((b) => {
      if (!q) return true;
      return (
        b.title.toLowerCase().includes(q) ||
        b.author.toLowerCase().includes(q) ||
        (b.series && b.series.toLowerCase().includes(q))
      );
    });

    return filtered.sort((a, b) => {
      if (sortKey === 'title') return a.title.localeCompare(b.title);
      if (sortKey === 'author') return a.author.localeCompare(b.author);
      if (sortKey === 'duration') return b.durationSec - a.durationSec;
      return (b.addedAt || '').localeCompare(a.addedAt || '');
    });
  }, [books, searchQuery, sortKey]);

  // Group books by series
  const { seriesGroups, standaloneBooks } = useMemo(() => {
    const map = new Map<string, SeriesGroup>();
    const standalones: KestrelBook[] = [];

    for (const b of books) {
      const parsed = parseBookSeries(b);
      if (parsed.seriesName) {
        let group = map.get(parsed.seriesName);
        if (!group) {
          group = {
            name: parsed.seriesName,
            author: b.author,
            books: [],
            totalDurationSec: 0,
            coverUrl: b.coverUrl || `/api/v1/books/${b.id}/cover`,
            completedCount: 0,
          };
          map.set(parsed.seriesName, group);
        }
        group.totalDurationSec += b.durationSec || 0;
        const saved = playbackMap[b.id];
        if (saved && (saved as any).completed) {
          group.completedCount++;
        }
        group.books.push({
          book: b,
          position: parsed.position,
          displayTitle: parsed.displayTitle,
        });
      } else {
        standalones.push(b);
      }
    }

    // Sort books inside each series by book number
    for (const group of map.values()) {
      group.books.sort((a, b) => (a.position || 999) - (b.position || 999));
      // Pick first book in sequence for series cover
      const firstBook = group.books[0]?.book;
      if (firstBook) {
        group.coverUrl = firstBook.coverUrl || `/api/v1/books/${firstBook.id}/cover`;
      }
    }

    const groups = Array.from(map.values()).sort((a, b) => b.books.length - a.books.length);
    return { seriesGroups: groups, standaloneBooks: standalones };
  }, [books, playbackMap]);

  // Active series drilldown
  const activeSeries = useMemo(() => {
    if (!selectedSeriesName) return null;
    return seriesGroups.find((g) => g.name === selectedSeriesName) || null;
  }, [selectedSeriesName, seriesGroups]);

  // All distinct series names for auto-complete suggestions
  const existingSeriesNames = useMemo(() => {
    const set = new Set<string>();
    for (const g of seriesGroups) {
      if (g.name) set.add(g.name);
    }
    for (const b of books) {
      if (b.series && b.series.trim()) set.add(b.series.trim());
    }
    return Array.from(set).sort((a, b) => a.localeCompare(b));
  }, [seriesGroups, books]);

  // Quick toggle individual book check status
  async function handleToggleBookCheck(book: KestrelBook) {
    try {
      await updateKestrelBook(book.id, {
        isChecked: !book.isChecked,
      });
      onRefreshLibrary();
    } catch {
      // ignore
    }
  }

  // Toggle check authority on all books in a series
  async function handleToggleSeriesCheck(seriesName: string, targetChecked: boolean) {
    try {
      await checkSeries(seriesName, targetChecked);
      onRefreshLibrary();
    } catch {
      // ignore
    }
  }

  async function handleRescan() {
    setRescanning(true);
    try {
      await rescanKestrelLibrary();
      onRefreshLibrary();
    } catch {
      // ignore
    } finally {
      setRescanning(false);
    }
  }

  // Batch auto-structure library with LibexDB (Respects Check Authority formula)
  async function handleBatchAutoStructure() {
    if (isAutoStructuring) return;

    // Filter to ONLY unchecked books (the user's check formula)
    const uncheckedBooks = books.filter((b) => !b.isChecked);
    const skippedCheckedCount = books.length - uncheckedBooks.length;

    if (uncheckedBooks.length === 0) {
      setAutoStructureResult({
        total: books.length,
        updated: 0,
        skipped: skippedCheckedCount,
        message: `All ${books.length} audiobooks are already verified and locked with Check Authority. Zero restructuring needed; all existing sequences preserved.`,
      });
      return;
    }

    setIsAutoStructuring(true);
    let updatedCount = 0;
    const total = uncheckedBooks.length;

    try {
      for (let i = 0; i < total; i++) {
        const b = uncheckedBooks[i];
        setAutoStructureProgress({
          current: i + 1,
          total,
          title: b.title,
          foundSeries: updatedCount,
          skippedChecked: skippedCheckedCount,
        });

        try {
          const matches = await searchLibexForBook(b.title, b.author);
          const matchWithSeries = matches.find((m) => m.seriesName);
          if (matchWithSeries && matchWithSeries.seriesName) {
            await updateKestrelBook(b.id, {
              series: matchWithSeries.seriesName,
              seriesPosition: matchWithSeries.seriesPosition,
            });
            updatedCount++;
          }
        } catch {
          // continue with next book
        }
      }

      onRefreshLibrary();
      setAutoStructureResult({
        total,
        updated: updatedCount,
        skipped: skippedCheckedCount,
        message: `Successfully structured ${updatedCount} out of ${total} unchecked audiobooks via LibexDB. Safely skipped ${skippedCheckedCount} verified/locked books.`,
      });
    } finally {
      setIsAutoStructuring(false);
      setAutoStructureProgress(null);
    }
  }

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-8 py-8 space-y-8">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="font-editorial text-2xl sm:text-3xl font-semibold text-white">
            My Audiobook Library
          </h1>
          <p className="text-xs sm:text-sm text-[#8E9BB3] mt-1 flex items-center gap-2 flex-wrap">
            <span>{books.length} audiobooks across {seriesGroups.length} series collections</span>
            <span className="text-[#6B768F]">·</span>
            <span className="text-emerald-400 font-mono font-medium flex items-center gap-1">
              <CheckCheck className="w-3.5 h-3.5" />
              <span>{totalChecked} / {books.length} Checked &amp; Locked</span>
            </span>
          </p>
        </div>

        <div className="flex items-center gap-3 flex-wrap">
          {/* View Mode Toggle */}
          <div className="flex items-center bg-[#101422] p-1 rounded-lg border border-white/[0.08]">
            <button
              type="button"
              onClick={() => {
                setViewMode('series');
                setSelectedSeriesName(null);
              }}
              className={`flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold transition-colors ${
                viewMode === 'series'
                  ? 'bg-[#E5A93C] text-[#090C12] shadow'
                  : 'text-[#8E9BB3] hover:text-white'
              }`}
            >
              <Layers className="w-3.5 h-3.5" />
              <span>Series &amp; Collections ({seriesGroups.length})</span>
            </button>
            <button
              type="button"
              onClick={() => {
                setViewMode('all');
                setSelectedSeriesName(null);
              }}
              className={`flex items-center gap-1.5 px-3 py-1.5 rounded-md text-xs font-semibold transition-colors ${
                viewMode === 'all'
                  ? 'bg-[#E5A93C] text-[#090C12] shadow'
                  : 'text-[#8E9BB3] hover:text-white'
              }`}
            >
              <LayoutGrid className="w-3.5 h-3.5" />
              <span>All Titles ({books.length})</span>
            </button>
          </div>

          {/* LibexDB Auto-Structure Button with Check Filter */}
          <button
            type="button"
            disabled={isAutoStructuring || rescanning}
            onClick={handleBatchAutoStructure}
            className={`inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg text-xs font-semibold border transition-colors shadow-sm disabled:opacity-50 ${
              books.length > 0 && totalChecked === books.length
                ? 'bg-emerald-500/15 text-emerald-300 border-emerald-500/30 hover:bg-emerald-500/25'
                : 'bg-[#E5A93C]/15 hover:bg-[#E5A93C]/25 text-[#E5A93C] border-[#E5A93C]/30'
            }`}
          >
            {isAutoStructuring ? (
              <Loader2 className="w-3.5 h-3.5 animate-spin text-[#E5A93C]" />
            ) : totalChecked === books.length && books.length > 0 ? (
              <CheckCheck className="w-3.5 h-3.5 text-emerald-400" />
            ) : (
              <Sparkles className="w-3.5 h-3.5 text-[#E5A93C]" />
            )}
            <span>
              {isAutoStructuring
                ? 'Auto-Structuring...'
                : totalChecked === books.length && books.length > 0
                ? 'All Books Checked & Locked'
                : `Auto-Structure (${books.length - totalChecked} Unchecked)`}
            </span>
          </button>

          {/* Rescan Button */}
          <button
            type="button"
            disabled={rescanning || isAutoStructuring}
            onClick={handleRescan}
            className="inline-flex items-center gap-2 px-3 py-2 rounded-lg bg-white/[0.08] hover:bg-white/[0.14] text-xs font-semibold text-white transition-colors disabled:opacity-50"
          >
            {rescanning ? (
              <Loader2 className="w-3.5 h-3.5 animate-spin text-[#E5A93C]" />
            ) : (
              <RotateCcw className="w-3.5 h-3.5 text-[#E5A93C]" />
            )}
            <span>{rescanning ? 'Scanning...' : 'Rescan'}</span>
          </button>
        </div>
      </div>

      {/* Continue Listening Shelf */}
      {continueListening.length > 0 && !selectedSeriesName && (
        <section className="space-y-3">
          <h2 className="font-editorial text-lg font-semibold text-white flex items-center gap-2">
            <span>Continue Listening</span>
            <span className="text-xs font-sans text-[#E5A93C] font-normal">
              · Remembers your position
            </span>
          </h2>

          <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-4">
            {continueListening.slice(0, 3).map(({ book, pct }) => (
              <motion.div
                key={book.id}
                whileHover={{ y: -3 }}
                whileTap={{ scale: 0.98 }}
                onClick={() => onPlayBook(book)}
                className="group p-3 rounded-xl border border-white/[0.09] bg-[#101422] hover:bg-[#151B2E] transition-colors cursor-pointer flex items-center gap-3.5 shadow-lg"
              >
                <img
                  src={book.coverUrl || `/api/v1/books/${book.id}/cover`}
                  alt=""
                  className="w-14 h-14 rounded-lg object-cover shrink-0 border border-white/[0.1]"
                  onError={(e) => {
                    (e.currentTarget as HTMLImageElement).src =
                      '/src/assets/images/collection_reincarnation_1795360420801.jpg';
                  }}
                />
                <div className="min-w-0 flex-1 space-y-1">
                  <p className="text-xs font-semibold text-white truncate leading-snug">
                    {book.title}
                  </p>
                  <p className="text-[11px] text-[#8E9BB3] truncate">{book.author}</p>
                  <div className="w-full bg-white/[0.1] h-1.5 rounded-full overflow-hidden mt-1.5">
                    <div
                      className="bg-[#E5A93C] h-full rounded-full transition-all duration-300"
                      style={{ width: `${pct}%` }}
                    />
                  </div>
                </div>
                <div className="p-2 rounded-full bg-[#E5A93C] text-[#090C12] shadow group-hover:scale-105 transition-transform shrink-0">
                  <Play className="w-4 h-4 fill-current ml-0.5" />
                </div>
              </motion.div>
            ))}
          </div>
        </section>
      )}

      {/* SERIES DRILLDOWN VIEW */}
      {viewMode === 'series' && activeSeries && (
        <section className="space-y-6">
          <div className="flex items-center gap-3">
            <button
              type="button"
              onClick={() => setSelectedSeriesName(null)}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-white/[0.08] hover:bg-white/[0.14] text-xs font-semibold text-white transition-colors"
            >
              <ArrowLeft className="w-3.5 h-3.5 text-[#E5A93C]" />
              <span>Back to Collections</span>
            </button>
            <span className="text-xs text-[#6B768F]">/</span>
            <span className="text-xs font-semibold text-[#E5A93C]">{activeSeries.name}</span>
          </div>

          {/* Series Hero Banner */}
          <div className="relative overflow-hidden rounded-2xl border border-white/[0.1] bg-gradient-to-r from-[#141A2D] to-[#0E121E] p-6 shadow-2xl flex flex-col md:flex-row items-start md:items-center justify-between gap-6">
            <div className="flex items-center gap-5">
              <div className="relative w-24 h-24 rounded-xl overflow-hidden shadow-2xl border border-white/[0.15] shrink-0">
                <img
                  src={activeSeries.coverUrl}
                  alt=""
                  className="w-full h-full object-cover"
                  onError={(e) => {
                    const alt = activeSeries.books.find((entry) => entry.book.id);
                    if (alt) {
                      (e.currentTarget as HTMLImageElement).src = `/api/v1/books/${alt.book.id}/cover`;
                    }
                  }}
                />
                <div className="absolute top-1.5 right-1.5 px-1.5 py-0.5 rounded bg-black/70 backdrop-blur text-[10px] font-mono text-[#E5A93C]">
                  {activeSeries.books.length} Books
                </div>
              </div>

              <div className="space-y-1">
                <div className="flex items-center gap-2 flex-wrap">
                  <div className="inline-flex items-center gap-1.5 px-2.5 py-0.5 rounded-full bg-[#E5A93C]/10 text-[#E5A93C] text-[10px] font-mono font-semibold uppercase tracking-wider">
                    Complete Series Collection
                  </div>
                  {activeSeries.books.length > 0 &&
                    activeSeries.books.every((b) => b.book.isChecked) && (
                      <div className="inline-flex items-center gap-1 px-2.5 py-0.5 rounded-full bg-emerald-500/20 text-emerald-400 border border-emerald-500/30 text-[10px] font-mono font-semibold">
                        <CheckCheck className="w-3 h-3" />
                        <span>Verified Sequence</span>
                      </div>
                    )}
                </div>
                <h2 className="font-editorial text-2xl font-semibold text-white">
                  {activeSeries.name}
                </h2>
                <p className="text-xs text-[#8E9BB3]">
                  By <span className="text-white font-medium">{activeSeries.author}</span> · {activeSeries.books.length} Volumes · Total Duration: {formatDuration(Math.round(activeSeries.totalDurationSec / 60))}
                </p>
              </div>
            </div>

            <div className="flex items-center gap-3 flex-wrap">
              {/* Check Series Authority Toggle */}
              {(() => {
                const allChecked =
                  activeSeries.books.length > 0 &&
                  activeSeries.books.every((b) => b.book.isChecked);
                const checkedCount = activeSeries.books.filter((b) => b.book.isChecked).length;

                return (
                  <button
                    type="button"
                    onClick={() => handleToggleSeriesCheck(activeSeries.name, !allChecked)}
                    title={
                      allChecked
                        ? 'All volumes checked and locked. Click to unlock series.'
                        : 'Check and lock all volumes in this series.'
                    }
                    className={`inline-flex items-center gap-1.5 px-3.5 py-2.5 rounded-xl text-xs font-semibold transition-all border ${
                      allChecked
                        ? 'bg-emerald-500/20 text-emerald-300 border-emerald-500/40 hover:bg-emerald-500/30'
                        : 'bg-white/[0.08] text-white hover:bg-white/[0.14] border-white/[0.1]'
                    }`}
                  >
                    <CheckCheck
                      className={`w-4 h-4 ${
                        allChecked ? 'text-emerald-400' : 'text-[#8E9BB3]'
                      }`}
                    />
                    <span>
                      {allChecked
                        ? 'Series Checked & Locked'
                        : `Check Series (${checkedCount}/${activeSeries.books.length})`}
                    </span>
                  </button>
                );
              })()}

              {/* Add Books to this series */}
              <button
                type="button"
                onClick={() => setIsAddBooksOpen(true)}
                className="inline-flex items-center gap-1.5 px-4 py-2.5 rounded-xl bg-white/[0.08] hover:bg-white/[0.14] text-xs font-semibold text-white transition-colors border border-white/[0.1]"
              >
                <Plus className="w-4 h-4 text-[#E5A93C]" />
                <span>Add Books</span>
              </button>

              <button
                type="button"
                onClick={() => {
                  if (activeSeries.books[0]) {
                    onPlayBook(activeSeries.books[0].book);
                  }
                }}
                className="inline-flex items-center gap-2 px-5 py-2.5 rounded-xl bg-[#E5A93C] hover:bg-[#F3B749] text-xs font-bold text-[#090C12] transition-colors shadow-lg shadow-[#E5A93C]/20 shrink-0"
              >
                <Play className="w-4 h-4 fill-current ml-0.5" />
                <span>Play Book 1</span>
              </button>
            </div>
          </div>

          {/* Books in this Series sorted by reading order */}
          <div className="space-y-3">
            <div className="flex items-center justify-between">
              <h3 className="text-sm font-semibold text-white flex items-center gap-2">
                <BookOpen className="w-4 h-4 text-[#E5A93C]" />
                <span>Reading Order Sequence</span>
              </h3>
              <span className="text-xs text-[#8E9BB3]">
                {activeSeries.books.length} Volumes
              </span>
            </div>

            <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 lg:grid-cols-4 gap-4">
              {activeSeries.books.map(({ book, position, displayTitle }) => {
                const saved = playbackMap[book.id];
                const pct = saved
                  ? Math.min(100, Math.round((saved.positionSec / (book.durationSec || 1)) * 100))
                  : 0;

                return (
                  <motion.div
                    key={book.id}
                    whileHover={{ y: -3 }}
                    whileTap={{ scale: 0.98 }}
                    onClick={() => onPlayBook(book)}
                    className="group relative flex flex-col rounded-xl overflow-hidden border border-white/[0.08] bg-[#101422] hover:border-[#E5A93C]/50 transition-colors cursor-pointer shadow-lg p-3 space-y-2.5"
                  >
                    <div className="relative aspect-square rounded-lg overflow-hidden border border-white/[0.08] bg-[#090C12]">
                      <img
                        src={book.coverUrl || `/api/v1/books/${book.id}/cover`}
                        alt=""
                        className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-105"
                        onError={(e) => {
                          if (activeSeries?.coverUrl && (e.currentTarget as HTMLImageElement).src !== activeSeries.coverUrl) {
                            (e.currentTarget as HTMLImageElement).src = activeSeries.coverUrl;
                          }
                        }}
                      />
                      {/* Volume badge */}
                      <div className="absolute top-2 left-2 px-2 py-0.5 rounded-md bg-black/75 backdrop-blur border border-white/[0.1] text-xs font-mono font-bold text-[#E5A93C]">
                        {position ? `#${position}` : 'Vol'}
                      </div>

                      {/* Quick Check button (top right) */}
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          handleToggleBookCheck(book);
                        }}
                        title={
                          book.isChecked
                            ? 'Checked & Locked (Click to unlock)'
                            : 'Mark as Checked (Locks sequence from auto-structuring)'
                        }
                        className={`absolute top-2 right-10 p-1.5 rounded-md backdrop-blur border transition-all z-20 ${
                          book.isChecked
                            ? 'bg-emerald-500/90 text-white border-emerald-400 shadow-md shadow-emerald-500/30'
                            : 'bg-black/75 text-[#8E9BB3] border-white/[0.15] hover:text-emerald-400 hover:border-emerald-500/50'
                        }`}
                      >
                        <CheckCheck className="w-3.5 h-3.5" />
                      </button>

                      {/* Edit Button overlay */}
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          setEditingBook(book);
                        }}
                        title="Edit Series or Volume Position"
                        className="absolute top-2 right-2 p-1.5 rounded-md bg-black/75 backdrop-blur border border-white/[0.15] text-[#CCD5E4] hover:text-[#E5A93C] hover:border-[#E5A93C] transition-colors z-20"
                      >
                        <Edit3 className="w-3.5 h-3.5" />
                      </button>

                      <div className="absolute inset-0 bg-gradient-to-t from-[#090C12]/90 via-transparent to-transparent opacity-0 group-hover:opacity-100 transition-opacity flex items-end justify-between p-2.5">
                        <span className="font-mono text-[10px] text-[#E5A93C] uppercase px-1.5 py-0.5 rounded bg-black/60">
                          {book.format}
                        </span>
                        <div className="p-2 rounded-full bg-[#E5A93C] text-[#090C12] shadow-lg">
                          <Play className="w-3.5 h-3.5 fill-current ml-0.5" />
                        </div>
                      </div>
                    </div>

                    <div className="space-y-1">
                      <div className="flex items-center justify-between gap-1">
                        <span className="text-[10px] font-mono text-[#E5A93C] font-semibold">
                          Volume {position ? `#${position}` : ''}
                        </span>
                        <div className="flex items-center gap-1.5">
                          {book.isChecked && (
                            <span className="flex items-center gap-1 text-[10px] text-emerald-400 font-mono font-semibold bg-emerald-500/15 px-1.5 py-0.5 rounded border border-emerald-500/25">
                              <CheckCheck className="w-3 h-3" />
                              <span>Checked</span>
                            </span>
                          )}
                          {saved && (saved as any).completed && (
                            <span className="flex items-center gap-1 text-[10px] text-[#5EEAB4]">
                              <CheckCircle2 className="w-3 h-3" />
                              <span>Finished</span>
                            </span>
                          )}
                        </div>
                      </div>
                      <h4 className="text-xs font-semibold text-white truncate leading-snug group-hover:text-[#E5A93C] transition-colors">
                        {displayTitle}
                      </h4>
                      <p className="text-[11px] text-[#8E9BB3] truncate">{book.author}</p>
                      <div className="flex items-center gap-1 font-mono text-[10px] text-[#6B768F] pt-0.5">
                        <Clock className="w-3 h-3 text-[#E5A93C]" />
                        <span>{formatDuration(Math.round(book.durationSec / 60))}</span>
                      </div>

                      {pct > 0 && !(saved && (saved as any).completed) && (
                        <div className="w-full bg-white/[0.1] h-1 rounded-full overflow-hidden mt-2">
                          <div
                            className="bg-[#E5A93C] h-full rounded-full transition-all duration-300"
                            style={{ width: `${pct}%` }}
                          />
                        </div>
                      )}
                    </div>
                  </motion.div>
                );
              })}
            </div>
          </div>
        </section>
      )}

      {/* SERIES & COLLECTIONS OVERVIEW */}
      {viewMode === 'series' && !activeSeries && (
        <section className="space-y-6">
          <div className="grid grid-cols-1 sm:grid-cols-2 md:grid-cols-3 gap-6">
            {seriesGroups.map((group) => {
              const allCheckedInGroup =
                group.books.length > 0 && group.books.every((b) => b.book.isChecked);

              return (
                <motion.div
                  key={group.name}
                  whileHover={{ y: -4 }}
                  whileTap={{ scale: 0.98 }}
                  onClick={() => setSelectedSeriesName(group.name)}
                  className="group relative flex flex-col rounded-2xl overflow-hidden border border-white/[0.09] bg-[#101422] hover:border-[#E5A93C]/50 hover:bg-[#141A2C] transition-all cursor-pointer shadow-xl p-5 space-y-4"
                >
                  {/* 3D Stacked Cover Artwork */}
                  <div className="relative aspect-[16/10] rounded-xl overflow-hidden bg-gradient-to-br from-[#1C2438] to-[#0A0D15] p-3 flex items-center justify-center border border-white/[0.08]">
                    {/* Layered background shadow covers */}
                    <div className="absolute w-28 h-28 rounded-lg bg-black/40 rotate-6 translate-x-4 translate-y-2 border border-white/[0.05]" />
                    <div className="absolute w-28 h-28 rounded-lg bg-black/50 -rotate-3 -translate-x-3 translate-y-1 border border-white/[0.05]" />
                    <img
                      src={group.coverUrl}
                      alt=""
                      className="relative w-32 h-32 rounded-lg object-cover shadow-2xl border border-white/[0.15] z-10 group-hover:scale-105 transition-transform duration-300"
                      onError={(e) => {
                        const alt = group.books.find(
                          (entry) => entry.book.id && `/api/v1/books/${entry.book.id}/cover` !== (e.currentTarget as HTMLImageElement).src
                        );
                        if (alt) {
                          (e.currentTarget as HTMLImageElement).src = `/api/v1/books/${alt.book.id}/cover`;
                        }
                      }}
                    />
                    <div className="absolute top-3 right-3 px-2 py-0.5 rounded-full bg-black/80 backdrop-blur border border-white/[0.1] text-[10px] font-mono font-bold text-[#E5A93C] z-20">
                      {group.books.length} Audiobooks
                    </div>

                    {allCheckedInGroup && (
                      <div className="absolute top-3 left-3 px-2 py-0.5 rounded-full bg-emerald-950/80 backdrop-blur border border-emerald-500/30 text-[10px] font-mono font-bold text-emerald-400 z-20 flex items-center gap-1">
                        <CheckCheck className="w-3 h-3" />
                        <span>Verified</span>
                      </div>
                    )}
                  </div>

                  <div className="space-y-1">
                    <div className="flex items-center justify-between">
                      <span className="text-[10px] font-mono uppercase tracking-wider text-[#E5A93C] font-semibold flex items-center gap-1">
                        <Folder className="w-3 h-3" />
                        <span>Series Collection</span>
                      </span>
                      <span className="font-mono text-[10px] text-[#8E9BB3]">
                        ~{Math.round(group.totalDurationSec / 3600)}h total
                      </span>
                    </div>
                    <h3 className="font-editorial text-lg font-bold text-white group-hover:text-[#E5A93C] transition-colors leading-snug">
                      {group.name}
                    </h3>
                    <p className="text-xs text-[#8E9BB3] truncate">{group.author}</p>
                  </div>

                  <div className="pt-2 border-t border-white/[0.06] flex items-center justify-between text-xs font-semibold text-[#E5A93C]">
                    <span>Explore Series Books</span>
                    <Play className="w-3.5 h-3.5 fill-current ml-0.5 group-hover:translate-x-1 transition-transform" />
                  </div>
                </motion.div>
              );
            })}
          </div>

          {/* Standalone Books (if any) */}
          {standaloneBooks.length > 0 && (
            <div className="space-y-4 pt-6">
              <h3 className="font-editorial text-lg font-semibold text-white flex items-center gap-2">
                <span>Standalone Audiobooks</span>
                <span className="text-xs font-sans text-[#8E9BB3] font-normal">
                  ({standaloneBooks.length} titles)
                </span>
              </h3>

              <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4">
                {standaloneBooks.map((b) => (
                  <motion.div
                    key={b.id}
                    whileHover={{ y: -4 }}
                    whileTap={{ scale: 0.98 }}
                    onClick={() => onPlayBook(b)}
                    className="group relative flex flex-col rounded-xl overflow-hidden border border-white/[0.08] bg-[#101422] hover:border-white/[0.2] transition-colors cursor-pointer shadow-lg p-3 space-y-2.5"
                  >
                    <div className="relative aspect-square rounded-lg overflow-hidden border border-white/[0.08] bg-[#090C12]">
                      <img
                        src={b.coverUrl || `/api/v1/books/${b.id}/cover`}
                        alt=""
                        className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-105"
                      />
                      {/* Quick check toggle */}
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          handleToggleBookCheck(b);
                        }}
                        title={b.isChecked ? 'Checked (Click to unlock)' : 'Mark as Checked'}
                        className={`absolute top-2 right-2 p-1.5 rounded-md backdrop-blur border transition-all z-20 ${
                          b.isChecked
                            ? 'bg-emerald-500/90 text-white border-emerald-400'
                            : 'bg-black/75 text-[#8E9BB3] border-white/[0.15] hover:text-emerald-400'
                        }`}
                      >
                        <CheckCheck className="w-3.5 h-3.5" />
                      </button>

                      <div className="absolute inset-0 bg-gradient-to-t from-[#090C12]/90 via-transparent to-transparent opacity-0 group-hover:opacity-100 transition-opacity flex items-end justify-between p-2.5">
                        <span className="font-mono text-[10px] text-[#E5A93C] uppercase px-1.5 py-0.5 rounded bg-black/60">
                          {b.format}
                        </span>
                        <div className="p-2 rounded-full bg-[#E5A93C] text-[#090C12] shadow-lg">
                          <Play className="w-3.5 h-3.5 fill-current ml-0.5" />
                        </div>
                      </div>
                    </div>

                    <div className="space-y-0.5 flex-1 flex flex-col justify-between">
                      <div>
                        <div className="flex items-center justify-between gap-1">
                          <h4 className="text-xs font-semibold text-white truncate leading-snug group-hover:text-[#E5A93C] transition-colors">
                            {b.title}
                          </h4>
                          {b.isChecked && (
                            <CheckCheck className="w-3 h-3 text-emerald-400 shrink-0" />
                          )}
                        </div>
                        <p className="text-[11px] text-[#8E9BB3] truncate">{b.author}</p>
                        <div className="flex items-center gap-1 font-mono text-[10px] text-[#6B768F] pt-1">
                          <Clock className="w-3 h-3 text-[#E5A93C]" />
                          <span>{formatDuration(Math.round(b.durationSec / 60))}</span>
                        </div>
                      </div>

                      {/* Assign to Series Button */}
                      <button
                        type="button"
                        onClick={(e) => {
                          e.stopPropagation();
                          setEditingBook(b);
                        }}
                        className="w-full mt-2 inline-flex items-center justify-center gap-1 px-2.5 py-1.5 rounded-lg bg-[#E5A93C]/15 hover:bg-[#E5A93C]/25 text-[#E5A93C] text-[11px] font-semibold transition-colors"
                      >
                        <Layers className="w-3 h-3" />
                        <span>Assign Series</span>
                      </button>
                    </div>
                  </motion.div>
                ))}
              </div>
            </div>
          )}
        </section>
      )}

      {/* ALL BOOKS FLAT GRID MODE */}
      {viewMode === 'all' && (
        <section className="space-y-6">
          {/* Search & Sort Bar */}
          <div className="flex flex-col sm:flex-row items-center justify-between gap-3 pt-2">
            <div className="relative w-full sm:w-80">
              <Search className="w-4 h-4 absolute left-3 top-1/2 -translate-y-1/2 text-[#6B768F]" />
              <input
                type="text"
                placeholder="Search title, author, series..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                className="w-full bg-[#101422] border border-white/[0.08] rounded-lg pl-9 pr-3 py-1.5 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C]"
              />
            </div>

            <div className="flex items-center gap-2 self-end sm:self-auto text-xs text-[#8E9BB3]">
              <span>Sort by:</span>
              <select
                value={sortKey}
                onChange={(e) => setSortKey(e.target.value as any)}
                className="bg-[#101422] border border-white/[0.08] rounded px-2.5 py-1 text-white focus:outline-none"
              >
                <option value="added">Recently Added</option>
                <option value="title">Title</option>
                <option value="author">Author</option>
                <option value="duration">Longest Duration</option>
              </select>
            </div>
          </div>

          {filteredBooks.length === 0 ? (
            <div className="py-20 text-center space-y-3 rounded-2xl border border-white/[0.06] bg-[#0C101A]">
              <HardDrive className="w-10 h-10 text-[#5B667E] mx-auto" />
              <p className="text-sm font-semibold text-white">No Audiobooks Found</p>
              <p className="text-xs text-[#8E9BB3] max-w-sm mx-auto">
                Drop your .m4b or .mp3 files into the server audiobooks folder, or use the Downloader to acquire new titles.
              </p>
            </div>
          ) : (
            <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4">
              {filteredBooks.map((b) => (
                <motion.div
                  key={b.id}
                  whileHover={{ y: -4 }}
                  whileTap={{ scale: 0.98 }}
                  onClick={() => onPlayBook(b)}
                  className="group relative flex flex-col rounded-xl overflow-hidden border border-white/[0.08] bg-[#101422] hover:border-white/[0.2] transition-colors cursor-pointer shadow-lg p-3 space-y-2.5"
                >
                  <div className="relative aspect-square rounded-lg overflow-hidden border border-white/[0.08] bg-[#090C12]">
                    <img
                      src={b.coverUrl || `/api/v1/books/${b.id}/cover`}
                      alt=""
                      className="w-full h-full object-cover transition-transform duration-300 group-hover:scale-105"
                      onError={(e) => {
                        (e.currentTarget as HTMLImageElement).src =
                          '/src/assets/images/collection_reincarnation_1795360420801.jpg';
                      }}
                    />
                    {/* Quick check toggle */}
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        handleToggleBookCheck(b);
                      }}
                      title={b.isChecked ? 'Checked & Locked' : 'Mark as Checked'}
                      className={`absolute top-2 right-2 p-1.5 rounded-md backdrop-blur border transition-all z-20 ${
                        b.isChecked
                          ? 'bg-emerald-500/90 text-white border-emerald-400 shadow-md shadow-emerald-500/30'
                          : 'bg-black/75 text-[#8E9BB3] border-white/[0.15] hover:text-emerald-400'
                      }`}
                    >
                      <CheckCheck className="w-3.5 h-3.5" />
                    </button>

                    <div className="absolute inset-0 bg-gradient-to-t from-[#090C12]/90 via-transparent to-transparent opacity-0 group-hover:opacity-100 transition-opacity flex items-end justify-between p-2.5">
                      <span className="font-mono text-[10px] text-[#E5A93C] uppercase px-1.5 py-0.5 rounded bg-black/60">
                        {b.format}
                      </span>
                      <div className="p-2 rounded-full bg-[#E5A93C] text-[#090C12] shadow-lg">
                        <Play className="w-3.5 h-3.5 fill-current ml-0.5" />
                      </div>
                    </div>
                  </div>

                  <div className="space-y-0.5 flex-1 flex flex-col justify-between">
                    <div>
                      {b.series && (
                        <p className="text-[10px] text-[#E5A93C] font-medium truncate">
                          {b.series} {b.seriesPosition ? `#${b.seriesPosition}` : ''}
                        </p>
                      )}
                      <div className="flex items-center justify-between gap-1">
                        <h3 className="text-xs font-semibold text-white truncate leading-snug group-hover:text-[#E5A93C] transition-colors">
                          {b.title}
                        </h3>
                        {b.isChecked && (
                          <span className="text-[9px] font-mono text-emerald-400 font-bold bg-emerald-500/15 px-1 py-0.5 rounded shrink-0">
                            ✓ LOCKED
                          </span>
                        )}
                      </div>
                      <p className="text-[11px] text-[#8E9BB3] truncate">{b.author}</p>
                      <div className="flex items-center gap-1 font-mono text-[10px] text-[#6B768F] pt-1">
                        <Clock className="w-3 h-3 text-[#E5A93C]" />
                        <span>{formatDuration(Math.round(b.durationSec / 60))}</span>
                      </div>
                    </div>

                    {/* Edit Series button */}
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        setEditingBook(b);
                      }}
                      className="w-full mt-2 inline-flex items-center justify-center gap-1 px-2 py-1 rounded-md bg-white/[0.06] hover:bg-white/[0.12] text-white/80 hover:text-white text-[11px] font-medium transition-colors"
                    >
                      <Edit3 className="w-3 h-3 text-[#E5A93C]" />
                      <span>{b.series ? 'Edit Series' : 'Assign Series'}</span>
                    </button>
                  </div>
                </motion.div>
              ))}
            </div>
          )}
        </section>
      )}

      {/* SERIES & COLLECTION EDITOR MODAL */}
      <SeriesCollectionModal
        book={editingBook}
        existingSeriesNames={existingSeriesNames}
        isOpen={Boolean(editingBook)}
        onClose={() => setEditingBook(null)}
        onSuccess={() => {
          onRefreshLibrary();
        }}
      />

      {/* ADD BOOKS TO SERIES MODAL */}
      <AddBooksToSeriesModal
        seriesName={activeSeries ? activeSeries.name : ''}
        existingBooksInSeries={activeSeries ? activeSeries.books.map((x) => x.book) : []}
        allBooks={books}
        isOpen={isAddBooksOpen && Boolean(activeSeries)}
        onClose={() => setIsAddBooksOpen(false)}
        onSuccess={() => {
          onRefreshLibrary();
          setIsAddBooksOpen(false);
        }}
      />

      {/* BATCH AUTO-STRUCTURE PROGRESS MODAL */}
      <AnimatePresence>
        {isAutoStructuring && autoStructureProgress && (
          <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="fixed inset-0 bg-black/80 backdrop-blur-md"
            />
            <motion.div
              initial={{ opacity: 0, scale: 0.95 }}
              animate={{ opacity: 1, scale: 1 }}
              exit={{ opacity: 0, scale: 0.95 }}
              className="relative w-full max-w-md p-6 rounded-2xl bg-[#0D111D] border border-white/[0.12] shadow-2xl z-10 space-y-4"
            >
              <div className="flex items-center gap-3">
                <div className="p-2.5 rounded-xl bg-[#E5A93C]/15 text-[#E5A93C]">
                  <Sparkles className="w-5 h-5 animate-spin" />
                </div>
                <div>
                  <h3 className="text-sm font-semibold text-white">
                    Auto-Structuring with LibexDB
                  </h3>
                  <p className="text-[11px] text-[#8E9BB3]">
                    Processing {autoStructureProgress.total} unchecked books (Skipped {autoStructureProgress.skippedChecked} verified books)...
                  </p>
                </div>
              </div>

              <div className="space-y-1.5 pt-2">
                <div className="flex items-center justify-between text-xs font-mono">
                  <span className="text-[#8E9BB3] truncate max-w-[200px]">
                    {autoStructureProgress.title}
                  </span>
                  <span className="text-[#E5A93C]">
                    {autoStructureProgress.current} / {autoStructureProgress.total}
                  </span>
                </div>
                <div className="w-full bg-white/[0.1] h-2 rounded-full overflow-hidden">
                  <div
                    className="bg-[#E5A93C] h-full rounded-full transition-all duration-300"
                    style={{
                      width: `${(autoStructureProgress.current / autoStructureProgress.total) * 100}%`,
                    }}
                  />
                </div>
              </div>

              <div className="text-[11px] font-mono text-[#5EEAB4] flex items-center gap-1.5 pt-1">
                <CheckCircle2 className="w-3.5 h-3.5" />
                <span>Found series for {autoStructureProgress.foundSeries} audiobooks so far</span>
              </div>
            </motion.div>
          </div>
        )}
      </AnimatePresence>

      {/* BATCH AUTO-STRUCTURE RESULT MODAL */}
      <AnimatePresence>
        {autoStructureResult && (
          <div className="fixed inset-0 z-50 flex items-center justify-center p-4">
            <motion.div
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              onClick={() => setAutoStructureResult(null)}
              className="fixed inset-0 bg-black/80 backdrop-blur-md"
            />
            <motion.div
              initial={{ opacity: 0, scale: 0.95 }}
              animate={{ opacity: 1, scale: 1 }}
              exit={{ opacity: 0, scale: 0.95 }}
              className="relative w-full max-w-md p-6 rounded-2xl bg-[#0D111D] border border-white/[0.12] shadow-2xl z-10 space-y-4"
            >
              <div className="flex items-center gap-3">
                <div className="p-2.5 rounded-xl bg-[#5EEAB4]/15 text-[#5EEAB4]">
                  <CheckCheck className="w-5 h-5" />
                </div>
                <div>
                  <h3 className="text-sm font-semibold text-white">
                    Auto-Structuring Complete!
                  </h3>
                  <p className="text-[11px] text-[#8E9BB3]">
                    {autoStructureResult.message}
                  </p>
                </div>
              </div>

              <div className="pt-2 flex justify-end">
                <button
                  type="button"
                  onClick={() => setAutoStructureResult(null)}
                  className="px-5 py-2 rounded-lg bg-[#E5A93C] text-[#090C12] text-xs font-bold shadow hover:bg-[#F3B749] transition-colors"
                >
                  View Structured Library
                </button>
              </div>
            </motion.div>
          </div>
        )}
      </AnimatePresence>
    </div>
  );
}
