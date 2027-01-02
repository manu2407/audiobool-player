import { useMemo, useState } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  CheckCircle2,
  ChevronDown,
  ChevronRight,
  Clock,
  Disc3,
  ExternalLink,
  HardDrive,
  Layers,
  RefreshCw,
  Search,
  Server,
} from 'lucide-react';
import type { KestrelBook, KestrelHealth } from '../services/kestrelApi';

interface LibraryInfoViewProps {
  books: KestrelBook[];
  health: KestrelHealth | null;
  onOpenLibrary: () => void;
  onRefresh: () => void;
}

type SortKey = 'size' | 'count' | 'duration' | 'efficiency' | 'name';

interface SeriesStorageStats {
  seriesName: string;
  isStandalone: boolean;
  books: KestrelBook[];
  totalBytes: number;
  totalSec: number;
  checkedCount: number;
  allChecked: boolean;
  formats: Record<string, { count: number; bytes: number }>;
  mbPerHour: number;
  avgKbps: number;
}

function formatBytes(bytes: number): string {
  if (!bytes || bytes <= 0) return '0 B';
  const gb = bytes / (1024 ** 3);
  if (gb >= 1) return `${gb.toFixed(2)} GB`;
  const mb = bytes / (1024 ** 2);
  if (mb >= 1) return `${mb.toFixed(1)} MB`;
  const kb = bytes / 1024;
  return `${kb.toFixed(0)} KB`;
}

function formatDuration(sec: number): string {
  if (!sec || sec <= 0) return '0m';
  const h = Math.floor(sec / 3600);
  const m = Math.floor((sec % 3600) / 60);
  if (h === 0) return `${m}m`;
  return `${h}h ${m}m`;
}

export function LibraryInfoView({
  books,
  health,
  onOpenLibrary,
  onRefresh,
}: LibraryInfoViewProps) {
  const [sortBy, setSortBy] = useState<SortKey>('size');
  const [query, setQuery] = useState('');
  const [expandedSeries, setExpandedSeries] = useState<Set<string>>(new Set());
  const [refreshing, setRefreshing] = useState(false);

  const summary = useMemo(() => {
    let totalBytes = 0;
    let totalSec = 0;
    let checkedBooks = 0;
    const formats: Record<string, { count: number; bytes: number; sec: number }> = {};
    const seriesMap = new Map<string, KestrelBook[]>();

    for (const b of books) {
      totalBytes += b.fileSizeBytes || 0;
      totalSec += b.durationSec || 0;
      if (b.isChecked) checkedBooks++;

      const fmt = (b.format || 'unknown').toLowerCase();
      if (!formats[fmt]) formats[fmt] = { count: 0, bytes: 0, sec: 0 };
      formats[fmt].count += 1;
      formats[fmt].bytes += b.fileSizeBytes || 0;
      formats[fmt].sec += b.durationSec || 0;

      const sName = b.series && b.series.trim() ? b.series.trim() : '__STANDALONE__';
      const arr = seriesMap.get(sName) || [];
      arr.push(b);
      seriesMap.set(sName, arr);
    }

    const seriesStats: SeriesStorageStats[] = Array.from(seriesMap.entries()).map(
      ([key, sBooks]) => {
        const isStandalone = key === '__STANDALONE__';
        const sortedBooks = [...sBooks].sort((a, b) => {
          const posA = a.seriesPosition ?? Number.MAX_SAFE_INTEGER;
          const posB = b.seriesPosition ?? Number.MAX_SAFE_INTEGER;
          if (posA !== posB) return posA - posB;
          return a.title.localeCompare(b.title);
        });

        let sBytes = 0;
        let sSec = 0;
        let sChecked = 0;
        const sFormats: Record<string, { count: number; bytes: number }> = {};

        for (const b of sortedBooks) {
          sBytes += b.fileSizeBytes || 0;
          sSec += b.durationSec || 0;
          if (b.isChecked) sChecked++;
          const fmt = (b.format || 'unknown').toLowerCase();
          if (!sFormats[fmt]) sFormats[fmt] = { count: 0, bytes: 0 };
          sFormats[fmt].count += 1;
          sFormats[fmt].bytes += b.fileSizeBytes || 0;
        }

        const hours = sSec > 0 ? sSec / 3600 : 0;
        const mbPerHour = hours > 0 ? sBytes / (1024 * 1024) / hours : 0;
        const avgKbps = sSec > 0 ? Math.round((sBytes * 8) / sSec / 1000) : 0;

        return {
          seriesName: isStandalone ? 'Standalone / Unassigned' : key,
          isStandalone,
          books: sortedBooks,
          totalBytes: sBytes,
          totalSec: sSec,
          checkedCount: sChecked,
          allChecked: sortedBooks.length > 0 && sChecked === sortedBooks.length,
          formats: sFormats,
          mbPerHour,
          avgKbps,
        };
      }
    );

    const totalHours = totalSec > 0 ? totalSec / 3600 : 0;
    const avgMbPerHour = totalHours > 0 ? totalBytes / (1024 * 1024) / totalHours : 0;
    const avgKbps = totalSec > 0 ? Math.round((totalBytes * 8) / totalSec / 1000) : 0;

    return {
      totalBytes,
      totalSec,
      totalBooks: books.length,
      checkedBooks,
      seriesCount: seriesStats.filter((s) => !s.isStandalone).length,
      formats,
      seriesStats,
      avgMbPerHour,
      avgKbps,
    };
  }, [books]);

  const filteredAndSorted = useMemo(() => {
    const q = query.trim().toLowerCase();
    const filtered = q
      ? summary.seriesStats.filter(
          (s) =>
            s.seriesName.toLowerCase().includes(q) ||
            s.books.some((b) => b.title.toLowerCase().includes(q))
        )
      : summary.seriesStats;

    return [...filtered].sort((a, b) => {
      if (sortBy === 'size') return b.totalBytes - a.totalBytes;
      if (sortBy === 'count') return b.books.length - a.books.length;
      if (sortBy === 'duration') return b.totalSec - a.totalSec;
      if (sortBy === 'efficiency') return b.mbPerHour - a.mbPerHour;
      return a.seriesName.localeCompare(b.seriesName);
    });
  }, [summary.seriesStats, query, sortBy]);

  const formatEntries = useMemo(
    () => Object.entries(summary.formats).sort((a, b) => b[1].bytes - a[1].bytes),
    [summary.formats]
  );

  function toggleExpand(name: string) {
    setExpandedSeries((prev) => {
      const next = new Set(prev);
      if (next.has(name)) next.delete(name);
      else next.add(name);
      return next;
    });
  }

  async function handleRefresh() {
    setRefreshing(true);
    try {
      await onRefresh();
    } finally {
      setTimeout(() => setRefreshing(false), 350);
    }
  }

  const formatColorMap: Record<string, string> = {
    m4b: 'bg-amber-400',
    mp3: 'bg-indigo-400',
    m4a: 'bg-emerald-400',
    opus: 'bg-cyan-400',
  };

  return (
    <div className="space-y-6 pb-16">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-end justify-between gap-4">
        <div>
          <h1 className="font-editorial text-2xl sm:text-3xl font-semibold text-white tracking-tight">
            Library Info & Storage
          </h1>
          <p className="text-sm text-[#8E9BB3] mt-1">
            Disk footprint, runtime, and codec efficiency broken down by series collection.
          </p>
        </div>

        <div className="flex items-center gap-2.5">
          <button
            type="button"
            onClick={onOpenLibrary}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg text-xs font-medium bg-white/[0.05] hover:bg-white/[0.09] border border-white/[0.08] text-[#EDF0F7] transition-colors"
          >
            <ExternalLink className="w-3.5 h-3.5 text-[#E5A93C]" />
            Open Library
          </button>
          <button
            type="button"
            onClick={handleRefresh}
            className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg text-xs font-medium bg-[#E5A93C]/15 hover:bg-[#E5A93C]/25 border border-[#E5A93C]/30 text-[#E5A93C] transition-colors"
          >
            <RefreshCw className={`w-3.5 h-3.5 ${refreshing ? 'animate-spin' : ''}`} />
            Refresh
          </button>
        </div>
      </div>

      {/* Top KPI Cards */}
      <div className="grid grid-cols-1 sm:grid-cols-2 xl:grid-cols-4 gap-4">
        <div className="rounded-xl bg-[#0E131D] border border-white/[0.07] p-4 space-y-1.5">
          <div className="flex items-center justify-between text-xs text-[#8E9BB3]">
            <span>Total Library Size</span>
            <HardDrive className="w-4 h-4 text-[#E5A93C]" />
          </div>
          <p className="font-mono tabular-nums text-2xl font-semibold text-white">
            {formatBytes(summary.totalBytes)}
          </p>
          <p className="text-xs text-[#6B768F] font-mono tabular-nums">
            {summary.totalBooks > 0
              ? `~${formatBytes(summary.totalBytes / summary.totalBooks)} avg / book`
              : 'No books indexed'}
          </p>
        </div>

        <div className="rounded-xl bg-[#0E131D] border border-white/[0.07] p-4 space-y-1.5">
          <div className="flex items-center justify-between text-xs text-[#8E9BB3]">
            <span>Collections & Volumes</span>
            <Layers className="w-4 h-4 text-indigo-400" />
          </div>
          <p className="font-mono tabular-nums text-2xl font-semibold text-white">
            {summary.seriesCount} <span className="text-base font-normal text-[#8E9BB3]">series</span>
          </p>
          <p className="text-xs text-[#6B768F] font-mono tabular-nums">
            {summary.totalBooks} audiobooks · {summary.checkedBooks} checked & locked
          </p>
        </div>

        <div className="rounded-xl bg-[#0E131D] border border-white/[0.07] p-4 space-y-1.5">
          <div className="flex items-center justify-between text-xs text-[#8E9BB3]">
            <span>Total Runtime & Bitrate</span>
            <Clock className="w-4 h-4 text-emerald-400" />
          </div>
          <p className="font-mono tabular-nums text-2xl font-semibold text-white">
            {formatDuration(summary.totalSec)}
          </p>
          <p className="text-xs text-[#6B768F] font-mono tabular-nums">
            {summary.avgMbPerHour.toFixed(1)} MB/hr · ~{summary.avgKbps} kbps avg
          </p>
        </div>

        <div className="rounded-xl bg-[#0E131D] border border-white/[0.07] p-4 space-y-1.5">
          <div className="flex items-center justify-between text-xs text-[#8E9BB3]">
            <span>Kestrel Server Status</span>
            <Server className="w-4 h-4 text-cyan-400" />
          </div>
          <p className="font-mono tabular-nums text-2xl font-semibold text-emerald-400 uppercase">
            {health?.status === 'ok' ? 'Online' : health?.status || 'Online'}
          </p>
          <p className="text-xs text-[#6B768F] font-mono tabular-nums">
            {health
              ? `RAM ${health.rssMb.toFixed(1)} / ${health.maxRamMb} MB · ${health.engine}`
              : 'Connected to Kestrel backend'}
          </p>
        </div>
      </div>

      {/* Format Distribution Bar */}
      {summary.totalBytes > 0 && (
        <div className="rounded-xl bg-[#0E131D] border border-white/[0.07] p-4 space-y-3">
          <div className="flex items-center justify-between">
            <div className="flex items-center gap-2 text-xs font-medium text-[#CBD5E1]">
              <Disc3 className="w-4 h-4 text-[#E5A93C]" />
              <span>Storage by Audio Format</span>
            </div>
            <span className="text-[11px] font-mono text-[#6B768F]">
              {formatEntries.length} format{formatEntries.length === 1 ? '' : 's'}
            </span>
          </div>

          <div className="h-2.5 w-full rounded-full bg-white/[0.05] overflow-hidden flex">
            {formatEntries.map(([fmt, stats]) => {
              const pct = (stats.bytes / summary.totalBytes) * 100;
              const colorClass = formatColorMap[fmt] || 'bg-slate-400';
              return (
                <div
                  key={fmt}
                  style={{ width: `${Math.max(pct, 1)}%` }}
                  className={`${colorClass} h-full border-r border-[#0E131D] last:border-r-0`}
                  title={`${fmt.toUpperCase()}: ${formatBytes(stats.bytes)} (${pct.toFixed(1)}%)`}
                />
              );
            })}
          </div>

          <div className="flex flex-wrap gap-3 pt-1">
            {formatEntries.map(([fmt, stats]) => {
              const pct = (stats.bytes / summary.totalBytes) * 100;
              const colorClass = formatColorMap[fmt] || 'bg-slate-400';
              return (
                <div
                  key={fmt}
                  className="inline-flex items-center gap-2 px-2.5 py-1 rounded-md bg-white/[0.03] border border-white/[0.06] text-xs"
                >
                  <span className={`w-2 h-2 rounded-full ${colorClass}`} />
                  <span className="font-mono font-semibold uppercase text-white">{fmt}</span>
                  <span className="font-mono tabular-nums text-[#8E9BB3]">
                    {formatBytes(stats.bytes)}
                  </span>
                  <span className="text-[11px] text-[#6B768F] font-mono tabular-nums">
                    ({stats.count} · {pct.toFixed(1)}%)
                  </span>
                </div>
              );
            })}
          </div>
        </div>
      )}

      {/* Filter & Sort Toolbar */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
        <div className="relative flex-1 max-w-sm">
          <Search className="w-4 h-4 text-[#6B768F] absolute left-3 top-1/2 -translate-y-1/2" />
          <input
            type="text"
            value={query}
            onChange={(e) => setQuery(e.target.value)}
            placeholder="Filter series or book title..."
            className="w-full pl-9 pr-3 py-2 rounded-lg bg-[#0E131D] border border-white/[0.08] text-sm text-white placeholder-[#6B768F] focus:outline-none focus:border-[#E5A93C]/50"
          />
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <span className="text-xs text-[#6B768F] mr-1">Sort:</span>
          {(
            [
              ['size', 'Largest Size'],
              ['count', 'Volumes'],
              ['duration', 'Duration'],
              ['efficiency', 'MB / Hour'],
              ['name', 'A–Z'],
            ] as const
          ).map(([key, label]) => (
            <button
              key={key}
              type="button"
              onClick={() => setSortBy(key)}
              className={`px-2.5 py-1.5 rounded-lg text-xs font-medium transition-colors ${
                sortBy === key
                  ? 'bg-[#E5A93C] text-[#090C12]'
                  : 'bg-[#0E131D] text-[#8E9BB3] hover:text-white border border-white/[0.07]'
              }`}
            >
              {label}
            </button>
          ))}
        </div>
      </div>

      {/* Series Storage Breakdown List */}
      <div className="rounded-xl bg-[#0E131D] border border-white/[0.07] overflow-hidden divide-y divide-white/[0.06]">
        {filteredAndSorted.length === 0 ? (
          <div className="p-10 text-center text-sm text-[#8E9BB3]">
            No series matched your filter.
          </div>
        ) : (
          filteredAndSorted.map((s) => {
            const pct =
              summary.totalBytes > 0 ? (s.totalBytes / summary.totalBytes) * 100 : 0;
            const isExpanded = expandedSeries.has(s.seriesName);
            const fmtKeys = Object.keys(s.formats).sort();

            return (
              <div key={s.seriesName} className="transition-colors hover:bg-white/[0.015]">
                <button
                  type="button"
                  onClick={() => toggleExpand(s.seriesName)}
                  className="w-full px-4 sm:px-5 py-4 text-left flex flex-col lg:flex-row lg:items-center justify-between gap-3"
                >
                  <div className="flex items-start sm:items-center gap-3 min-w-0 flex-1">
                    <span className="mt-0.5 sm:mt-0 text-[#6B768F]">
                      {isExpanded ? (
                        <ChevronDown className="w-4 h-4 text-[#E5A93C]" />
                      ) : (
                        <ChevronRight className="w-4 h-4" />
                      )}
                    </span>

                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-2">
                        <span className="font-medium text-white truncate">
                          {s.seriesName}
                        </span>
                        {s.allChecked && (
                          <span className="inline-flex items-center gap-1 px-1.5 py-0.5 rounded bg-emerald-500/15 border border-emerald-500/30 text-[10px] font-medium text-emerald-400">
                            <CheckCircle2 className="w-3 h-3" />
                            Verified
                          </span>
                        )}
                        {fmtKeys.map((fmt) => (
                          <span
                            key={fmt}
                            className="px-1.5 py-0.5 rounded bg-white/[0.05] border border-white/[0.08] font-mono text-[10px] uppercase text-[#94A0B8]"
                          >
                            {fmt}
                          </span>
                        ))}
                      </div>

                      {/* Proportional storage bar */}
                      <div className="mt-2 flex items-center gap-2.5 max-w-md">
                        <div className="flex-1 h-1.5 rounded-full bg-white/[0.06] overflow-hidden">
                          <div
                            className="h-full rounded-full bg-gradient-to-r from-[#E5A93C] to-amber-300"
                            style={{ width: `${Math.max(pct, 1.5)}%` }}
                          />
                        </div>
                        <span className="font-mono tabular-nums text-[11px] text-[#6B768F] w-11 text-right">
                          {pct.toFixed(1)}%
                        </span>
                      </div>
                    </div>
                  </div>

                  {/* Right-hand metrics */}
                  <div className="grid grid-cols-3 sm:flex sm:items-center gap-4 sm:gap-7 pl-7 lg:pl-0 shrink-0">
                    <div>
                      <p className="text-[10px] uppercase tracking-wider text-[#6B768F]">
                        Volumes
                      </p>
                      <p className="font-mono tabular-nums text-sm text-[#EDF0F7]">
                        {s.books.length}
                      </p>
                    </div>

                    <div>
                      <p className="text-[10px] uppercase tracking-wider text-[#6B768F]">
                        Duration
                      </p>
                      <p className="font-mono tabular-nums text-sm text-[#EDF0F7]">
                        {formatDuration(s.totalSec)}
                      </p>
                    </div>

                    <div className="hidden sm:block">
                      <p className="text-[10px] uppercase tracking-wider text-[#6B768F]">
                        Density
                      </p>
                      <p className="font-mono tabular-nums text-sm text-[#94A0B8]">
                        {s.mbPerHour.toFixed(1)} MB/hr
                        <span className="text-[11px] text-[#6B768F] ml-1">
                          (~{s.avgKbps}k)
                        </span>
                      </p>
                    </div>

                    <div className="text-right min-w-[82px]">
                      <p className="text-[10px] uppercase tracking-wider text-[#6B768F]">
                        Size
                      </p>
                      <p className="font-mono tabular-nums text-sm font-semibold text-[#E5A93C]">
                        {formatBytes(s.totalBytes)}
                      </p>
                    </div>
                  </div>
                </button>

                {/* Expandable Per-Volume Breakdown */}
                <AnimatePresence initial={false}>
                  {isExpanded && (
                    <motion.div
                      initial={{ height: 0, opacity: 0 }}
                      animate={{ height: 'auto', opacity: 1 }}
                      exit={{ height: 0, opacity: 0 }}
                      transition={{ duration: 0.18 }}
                      className="overflow-hidden bg-[#090C12]/60 border-t border-white/[0.05]"
                    >
                      <div className="px-4 sm:px-10 py-3 space-y-1.5">
                        <div className="grid grid-cols-12 text-[10px] uppercase tracking-wider text-[#6B768F] pb-1 border-b border-white/[0.05]">
                          <span className="col-span-6 sm:col-span-6">Book</span>
                          <span className="col-span-2 text-center">Format</span>
                          <span className="col-span-2 text-right">Duration</span>
                          <span className="col-span-2 text-right">Size</span>
                        </div>
                        {s.books.map((book) => (
                          <div
                            key={book.id}
                            className="grid grid-cols-12 items-center py-1.5 text-xs gap-2"
                          >
                            <div className="col-span-6 flex items-center gap-2 min-w-0">
                              <span className="font-mono text-[11px] text-[#E5A93C] shrink-0">
                                {book.seriesPosition !== undefined &&
                                book.seriesPosition !== null
                                  ? `#${book.seriesPosition}`
                                  : '•'}
                              </span>
                              <span className="text-[#EDF0F7] truncate" title={book.title}>
                                {book.title}
                              </span>
                            </div>
                            <div className="col-span-2 text-center">
                              <span className="px-1.5 py-0.5 rounded bg-white/[0.05] font-mono text-[10px] uppercase text-[#94A0B8]">
                                {book.format}
                              </span>
                            </div>
                            <div className="col-span-2 text-right font-mono tabular-nums text-[#8E9BB3]">
                              {formatDuration(book.durationSec)}
                            </div>
                            <div className="col-span-2 text-right font-mono tabular-nums text-white font-medium">
                              {formatBytes(book.fileSizeBytes)}
                            </div>
                          </div>
                        ))}
                      </div>
                    </motion.div>
                  )}
                </AnimatePresence>
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}
