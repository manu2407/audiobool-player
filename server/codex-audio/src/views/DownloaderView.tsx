import { useEffect, useRef, useState } from 'react';
import {
  Check,
  Copy,
  Download,
  ExternalLink,
  HardDrive,
  Link as LinkIcon,
  Loader2,
  Pause,
  Play,
  Search,
  Sparkles,
  Trash2,
  Wifi,
  X,
} from 'lucide-react';
import type {
  KestrelDownloadJob,
  KestrelHealth,
  SourceSearchResult,
} from '../services/kestrelApi';
import {
  acquireDirectMagnet,
  acquireSourceItem,
  computeDownloadProgress,
  deleteDownload,
  pauseDownload,
  resumeDownload,
  searchAudiobookSources,
} from '../services/kestrelApi';

interface DownloaderViewProps {
  downloads: KestrelDownloadJob[];
  health: KestrelHealth | null;
  onRefreshDownloads: () => void;
  initialSearchQuery?: string | null;
  onClearInitialSearch?: () => void;
}

function formatSpeed(bps?: number): string {
  if (!bps || isNaN(bps) || bps <= 0) return '0 KB/s';
  const kb = bps / 1024;
  if (kb < 1024) return `${kb.toFixed(1)} KB/s`;
  const mb = kb / 1024;
  return `${mb.toFixed(2)} MB/s`;
}

function formatEta(sec?: number): string {
  if (!sec || sec <= 0 || sec > 86400 * 7) return '—';
  const m = Math.floor(sec / 60);
  const s = sec % 60;
  if (m < 60) return `${m}m ${s}s`;
  const h = Math.floor(m / 60);
  return `${h}h ${m % 60}m`;
}

export function DownloaderView({
  downloads,
  health,
  onRefreshDownloads,
  initialSearchQuery,
  onClearInitialSearch,
}: DownloaderViewProps) {
  // Direct Magnet Input States
  const [magnetInput, setMagnetInput] = useState('');
  const [customTitle, setCustomTitle] = useState('');
  const [submitting, setSubmitting] = useState(false);
  const [actionError, setActionError] = useState<string | null>(null);

  // RaveBSD / AudiobookBay Search States
  const [searchQuery, setSearchQuery] = useState(initialSearchQuery || '');
  const [isSearching, setIsSearching] = useState(false);
  const [searchResults, setSearchResults] = useState<SourceSearchResult[]>([]);
  const [searchError, setSearchError] = useState<string | null>(null);
  const [hasSearched, setHasSearched] = useState(false);
  const [acquiringId, setAcquiringId] = useState<string | null>(null);
  const [acquiredIds, setAcquiredIds] = useState<Set<string>>(new Set());
  const [copiedId, setCopiedId] = useState<string | null>(null);

  const activeDownloadsRef = useRef<HTMLDivElement | null>(null);

  // Auto-search if an initialSearchQuery was passed (e.g. from TitlePreviewModal)
  useEffect(() => {
    if (initialSearchQuery && initialSearchQuery.trim()) {
      setSearchQuery(initialSearchQuery.trim());
      executeSearch(initialSearchQuery.trim());
      if (onClearInitialSearch) {
        onClearInitialSearch();
      }
    }
  }, [initialSearchQuery]);

  async function executeSearch(queryToSearch: string) {
    const q = queryToSearch.trim();
    if (!q) return;

    setIsSearching(true);
    setSearchError(null);
    setHasSearched(true);

    try {
      const results = await searchAudiobookSources(q);
      setSearchResults(results);
    } catch (err: any) {
      setSearchError(err?.message || 'Failed to search AudiobookBay. Please try again.');
      setSearchResults([]);
    } finally {
      setIsSearching(false);
    }
  }

  function handleSearchSubmit(e: React.FormEvent) {
    e.preventDefault();
    executeSearch(searchQuery);
  }

  async function handleAcquireResult(item: SourceSearchResult) {
    setAcquiringId(item.id);
    setActionError(null);
    try {
      await acquireSourceItem(item);
      setAcquiredIds((prev) => new Set(prev).add(item.id));
      onRefreshDownloads();

      // Smooth scroll to active downloads queue
      setTimeout(() => {
        activeDownloadsRef.current?.scrollIntoView({ behavior: 'smooth' });
      }, 300);
    } catch (err: any) {
      setActionError(err?.message || 'Failed to start download');
    } finally {
      setAcquiringId(null);
    }
  }

  async function handleStartDownload(e: React.FormEvent) {
    e.preventDefault();
    if (!magnetInput.trim()) return;

    setSubmitting(true);
    setActionError(null);
    try {
      await acquireDirectMagnet(magnetInput.trim(), customTitle.trim() || undefined);
      setMagnetInput('');
      setCustomTitle('');
      onRefreshDownloads();

      setTimeout(() => {
        activeDownloadsRef.current?.scrollIntoView({ behavior: 'smooth' });
      }, 300);
    } catch (err: any) {
      setActionError(err?.message || 'Failed to start download');
    } finally {
      setSubmitting(false);
    }
  }

  function copyMagnetToClipboard(id: string, magnet?: string) {
    if (!magnet) return;
    navigator.clipboard.writeText(magnet).then(() => {
      setCopiedId(id);
      setTimeout(() => setCopiedId(null), 2000);
    });
  }

  return (
    <div className="max-w-7xl mx-auto px-4 sm:px-8 py-8 space-y-8">
      {/* Header */}
      <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-4">
        <div>
          <h1 className="font-editorial text-2xl sm:text-3xl font-semibold text-white">
            Audiobook Downloader & Torrents
          </h1>
          <p className="text-xs sm:text-sm text-[#8E9BB3] mt-1">
            AudiobookBay discovery with native librqbit BitTorrent engine and auto-import
          </p>
        </div>

        {health && (
          <div className="flex items-center gap-3">
            <div className="flex items-center gap-2 px-3 py-1.5 rounded-lg bg-[#111522] border border-white/[0.08] text-xs">
              <span className="w-2 h-2 rounded-full bg-emerald-400 animate-pulse" />
              <span className="text-[#8E9BB3]">RAM:</span>
              <strong className="text-white font-mono">{health.rssMb} MB / {health.maxRamMb} MB</strong>
            </div>
            <div className="flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#111522] border border-white/[0.08] text-xs text-[#CBD5E1]">
              <Wifi className="w-3.5 h-3.5 text-[#E5A93C]" />
              <span>librqbit v9.1</span>
            </div>
          </div>
        )}
      </div>

      {actionError && (
        <div className="p-4 rounded-xl bg-rose-500/10 border border-rose-500/20 text-rose-300 text-xs flex items-center justify-between gap-3">
          <span>{actionError}</span>
          <button
            type="button"
            onClick={() => setActionError(null)}
            className="p-1 text-rose-400 hover:text-white"
          >
            <X className="w-4 h-4" />
          </button>
        </div>
      )}

      {/* 1. AudiobookBay Provider Search (RaveBSD) */}
      <section className="p-5 sm:p-6 rounded-2xl border border-white/[0.1] bg-[#0E121E] shadow-2xl space-y-5">
        <div className="flex flex-col sm:flex-row sm:items-center justify-between gap-3">
          <div className="flex items-center gap-2.5">
            <div className="p-2 rounded-lg bg-emerald-500/10 text-emerald-400">
              <Sparkles className="w-4 h-4" />
            </div>
            <div>
              <h2 className="font-editorial text-base sm:text-lg font-semibold text-white">
                AudiobookBay Release Search
              </h2>
              <p className="text-xs text-[#8E9BB3]">
                Live torrent & magnet lookup powered by RaveBSD API (AudiobookBay provider)
              </p>
            </div>
          </div>
          <div className="flex items-center gap-2 text-xs font-mono px-2.5 py-1 rounded bg-black/40 border border-white/[0.08] text-[#8E9BB3] self-start sm:self-auto">
            <span className="w-1.5 h-1.5 rounded-full bg-emerald-400" />
            <span>Provider: audiobookbay</span>
          </div>
        </div>

        {/* Search Input Form */}
        <form onSubmit={handleSearchSubmit} className="flex flex-col sm:flex-row gap-2.5">
          <div className="relative flex-1">
            <Search className="absolute left-3.5 top-1/2 -translate-y-1/2 w-4 h-4 text-[#5B667E]" />
            <input
              type="text"
              value={searchQuery}
              onChange={(e) => setSearchQuery(e.target.value)}
              placeholder="Search AudiobookBay for title, series, or author..."
              className="w-full bg-[#141A2B] border border-white/[0.1] rounded-lg pl-10 pr-10 py-2.5 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C]"
            />
            {searchQuery && (
              <button
                type="button"
                onClick={() => setSearchQuery('')}
                className="absolute right-3 top-1/2 -translate-y-1/2 p-1 text-[#5B667E] hover:text-white"
              >
                <X className="w-3.5 h-3.5" />
              </button>
            )}
          </div>
          <button
            type="submit"
            disabled={isSearching || !searchQuery.trim()}
            className="inline-flex items-center justify-center gap-2 px-6 py-2.5 rounded-lg bg-emerald-500 hover:bg-emerald-400 text-[#090C12] text-xs font-bold transition-colors disabled:opacity-50 shrink-0"
          >
            {isSearching ? <Loader2 className="w-4 h-4 animate-spin" /> : <Search className="w-4 h-4" />}
            <span>{isSearching ? 'Searching...' : 'Find Releases'}</span>
          </button>
        </form>

        {/* Search Loading State */}
        {isSearching && (
          <div className="py-12 text-center space-y-3 rounded-xl border border-white/[0.06] bg-[#0A0D16]">
            <Loader2 className="w-7 h-7 animate-spin text-emerald-400 mx-auto" />
            <p className="text-xs font-semibold text-white">Scraping AudiobookBay Releases...</p>
            <p className="text-[11px] text-[#8E9BB3]">
              Searching RaveBSD AudiobookBay index for "{searchQuery}"
            </p>
          </div>
        )}

        {/* Search Error State */}
        {!isSearching && searchError && (
          <div className="p-4 rounded-xl bg-amber-500/10 border border-amber-500/20 text-amber-300 text-xs flex flex-col sm:flex-row sm:items-center justify-between gap-3">
            <p>{searchError}</p>
            <button
              type="button"
              onClick={() => executeSearch(searchQuery)}
              className="px-3 py-1 rounded bg-amber-500/20 hover:bg-amber-500/30 font-semibold self-start sm:self-auto"
            >
              Retry
            </button>
          </div>
        )}

        {/* Empty Results State */}
        {!isSearching && !searchError && hasSearched && searchResults.length === 0 && (
          <div className="py-12 text-center space-y-2 rounded-xl border border-white/[0.06] bg-[#0A0D16]">
            <Search className="w-7 h-7 text-[#5B667E] mx-auto" />
            <p className="text-xs font-medium text-white">No Matching Releases Found</p>
            <p className="text-[11px] text-[#8E9BB3] max-w-md mx-auto">
              AudiobookBay did not return results for "{searchQuery}". Try searching only the primary book title without author names or volume subtitles.
            </p>
          </div>
        )}

        {/* Found Results List */}
        {!isSearching && searchResults.length > 0 && (
          <div className="space-y-3 pt-1">
            <div className="flex items-center justify-between text-xs text-[#8E9BB3]">
              <span className="font-semibold text-white">
                Found {searchResults.length} {searchResults.length === 1 ? 'Release' : 'Releases'} on AudiobookBay
              </span>
              <span>Sorted by relevance</span>
            </div>

            <div className="divide-y divide-white/[0.06] rounded-xl border border-white/[0.08] bg-[#0B0E17] overflow-hidden">
              {searchResults.map((item) => {
                const magnet = item.links?.magnet_uri;
                const isAcquiring = acquiringId === item.id;
                const isQueued = acquiredIds.has(item.id);
                const isCopied = copiedId === item.id;

                return (
                  <div
                    key={item.id}
                    className="p-4 sm:p-5 flex flex-col lg:flex-row lg:items-center justify-between gap-4 hover:bg-white/[0.02] transition-colors"
                  >
                    <div className="min-w-0 flex-1 space-y-2">
                      {/* Meta Badges */}
                      <div className="flex flex-wrap items-center gap-2">
                        {item.metadata.format && (
                          <span className="text-[10px] font-mono uppercase px-2 py-0.5 rounded font-semibold bg-emerald-500/20 text-emerald-400 border border-emerald-500/30">
                            {item.metadata.format}
                          </span>
                        )}
                        {item.metadata.bitrate && (
                          <span className="text-[10px] font-mono px-2 py-0.5 rounded font-semibold bg-blue-500/20 text-blue-400 border border-blue-500/30">
                            {item.metadata.bitrate}
                          </span>
                        )}
                        {item.metadata.filesize_display && (
                          <span className="text-[10px] font-mono px-2 py-0.5 rounded font-semibold bg-purple-500/20 text-purple-400 border border-purple-500/30">
                            {item.metadata.filesize_display}
                          </span>
                        )}
                        {item.links?.source_page && (
                          <a
                            href={item.links.source_page}
                            target="_blank"
                            rel="noopener noreferrer"
                            className="inline-flex items-center gap-1 text-[10px] text-[#8E9BB3] hover:text-[#CBD5E1] transition-colors"
                          >
                            <span>AudiobookBay Page</span>
                            <ExternalLink className="w-3 h-3" />
                          </a>
                        )}
                      </div>

                      {/* Title & Creators */}
                      <div>
                        <h3 className="text-sm font-semibold text-white leading-snug">
                          {item.metadata.title}
                        </h3>
                        <p className="text-xs text-[#8E9BB3] mt-0.5">
                          {item.metadata.author && <span>By {item.metadata.author}</span>}
                          {item.metadata.author && item.metadata.narrator && <span> · </span>}
                          {item.metadata.narrator && (
                            <span className="text-[#CBD5E1]">Narrated by {item.metadata.narrator}</span>
                          )}
                        </p>
                      </div>

                      {/* Magnet Link Preview */}
                      {magnet && (
                        <div className="flex items-center gap-2 pt-0.5">
                          <code className="text-[10px] font-mono text-[#5B667E] truncate max-w-sm">
                            {magnet}
                          </code>
                          <button
                            type="button"
                            onClick={() => copyMagnetToClipboard(item.id, magnet)}
                            className="inline-flex items-center gap-1 px-2 py-0.5 rounded text-[10px] font-mono text-[#8E9BB3] hover:text-white bg-white/[0.04] hover:bg-white/[0.08] transition-colors shrink-0"
                            title="Copy magnet link to clipboard"
                          >
                            {isCopied ? (
                              <>
                                <Check className="w-3 h-3 text-emerald-400" />
                                <span className="text-emerald-400">Copied!</span>
                              </>
                            ) : (
                              <>
                                <Copy className="w-3 h-3" />
                                <span>Copy Magnet</span>
                              </>
                            )}
                          </button>
                        </div>
                      )}
                    </div>

                    {/* Action CTA */}
                    <div className="shrink-0 flex items-center gap-2 self-end lg:self-auto">
                      <button
                        type="button"
                        disabled={isAcquiring || isQueued}
                        onClick={() => handleAcquireResult(item)}
                        className={`inline-flex items-center gap-2 px-5 py-2.5 rounded-lg text-xs font-bold transition-all shadow-md ${
                          isQueued
                            ? 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/40 cursor-default'
                            : 'bg-emerald-500 hover:bg-emerald-400 text-[#090C12]'
                        } disabled:opacity-75`}
                      >
                        {isAcquiring ? (
                          <Loader2 className="w-4 h-4 animate-spin" />
                        ) : isQueued ? (
                          <Check className="w-4 h-4" />
                        ) : (
                          <Download className="w-4 h-4" />
                        )}
                        <span>
                          {isAcquiring
                            ? 'Queueing...'
                            : isQueued
                            ? 'Queued in Engine'
                            : 'Download to Server'}
                        </span>
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
          </div>
        )}
      </section>

      {/* 2. Direct Magnet URL Downloader Card */}
      <section className="p-5 sm:p-6 rounded-2xl border border-white/[0.1] bg-[#0E121E] shadow-2xl space-y-4">
        <div className="flex items-center gap-2.5">
          <div className="p-2 rounded-lg bg-[#E5A93C]/10 text-[#E5A93C]">
            <LinkIcon className="w-4 h-4" />
          </div>
          <div>
            <h2 className="font-editorial text-base sm:text-lg font-semibold text-white">
              Direct Magnet & Torrent Acquisition
            </h2>
            <p className="text-xs text-[#8E9BB3]">
              Paste any magnet link from your clipboard to immediately download and import to the library.
            </p>
          </div>
        </div>

        <form onSubmit={handleStartDownload} className="space-y-3">
          <div className="grid grid-cols-1 md:grid-cols-12 gap-3">
            <div className="md:col-span-8">
              <input
                type="text"
                required
                placeholder="magnet:?xt=urn:btih:..."
                value={magnetInput}
                onChange={(e) => setMagnetInput(e.target.value)}
                className="w-full bg-[#141A2B] border border-white/[0.1] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C] font-mono"
              />
            </div>
            <div className="md:col-span-4">
              <input
                type="text"
                placeholder="Optional custom title"
                value={customTitle}
                onChange={(e) => setCustomTitle(e.target.value)}
                className="w-full bg-[#141A2B] border border-white/[0.1] rounded-lg px-3.5 py-2.5 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C]"
              />
            </div>
          </div>

          <div className="flex justify-end">
            <button
              type="submit"
              disabled={submitting || !magnetInput.trim()}
              className="inline-flex items-center gap-2 px-5 py-2 rounded-lg bg-[#E5A93C] hover:bg-[#EEB64E] text-[#090C12] text-xs font-semibold transition-colors disabled:opacity-50"
            >
              {submitting ? (
                <Loader2 className="w-4 h-4 animate-spin" />
              ) : (
                <Download className="w-4 h-4" />
              )}
              <span>{submitting ? 'Acquiring...' : 'Download to Server'}</span>
            </button>
          </div>
        </form>
      </section>

      {/* 3. Active & Completed Downloads Queue */}
      <section ref={activeDownloadsRef} className="space-y-4">
        <h2 className="font-editorial text-lg font-semibold text-white">
          Active Downloads ({downloads.length})
        </h2>

        {downloads.length === 0 ? (
          <div className="py-16 text-center space-y-2 rounded-2xl border border-white/[0.06] bg-[#0C101A]">
            <HardDrive className="w-8 h-8 text-[#5B667E] mx-auto" />
            <p className="text-xs font-medium text-white">No Active Download Tasks</p>
            <p className="text-[11px] text-[#8E9BB3]">
              Search AudiobookBay above or paste a magnet link to start downloading.
            </p>
          </div>
        ) : (
          <div className="divide-y divide-white/[0.06] rounded-xl border border-white/[0.08] bg-[#0E121E] overflow-hidden">
            {downloads.map((job) => {
              const isDone = job.status === 'complete' || job.status === 'imported';
              const isPaused = job.status === 'paused';
              const progressPct = Number(computeDownloadProgress(job)) || 0;
              const speed = job.speedBps || job.downloadSpeedBps || 0;
              const peers = job.peers ?? 0;

              return (
                <div key={job.id} className="p-4 sm:p-5 flex flex-col sm:flex-row sm:items-center justify-between gap-4">
                  <div className="min-w-0 flex-1 space-y-2">
                    <div className="flex items-center gap-2.5">
                      <span
                        className={`text-[10px] font-mono uppercase px-2 py-0.5 rounded font-semibold ${
                          isDone
                            ? 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/30'
                            : isPaused
                            ? 'bg-amber-500/20 text-amber-400 border border-amber-500/30'
                            : 'bg-blue-500/20 text-blue-400 border border-blue-500/30 animate-pulse'
                        }`}
                      >
                        {job.status}
                      </span>
                      <h3 className="text-sm font-semibold text-white truncate">
                        {job.title}
                      </h3>
                    </div>

                    {/* Progress Bar */}
                    <div className="space-y-1">
                      <div className="w-full bg-white/[0.08] h-1.5 rounded-full overflow-hidden">
                        <div
                          className={`h-full rounded-full transition-all duration-300 ${
                            isDone ? 'bg-emerald-400' : 'bg-[#E5A93C]'
                          }`}
                          style={{ width: `${progressPct}%` }}
                        />
                      </div>
                      <div className="flex items-center justify-between text-[11px] font-mono text-[#8E9BB3]">
                        <span>{progressPct.toFixed(1)}%</span>
                        {!isDone && (
                          <div className="flex items-center gap-3">
                            <span>Down: {formatSpeed(speed)}</span>
                            <span>Peers: {peers}</span>
                            <span>ETA: {formatEta(job.etaSec)}</span>
                          </div>
                        )}
                      </div>
                    </div>
                  </div>

                  {/* Actions */}
                  <div className="flex items-center gap-2 self-end sm:self-auto shrink-0">
                    {!isDone && (
                      <button
                        type="button"
                        onClick={async () => {
                          if (isPaused) await resumeDownload(job.id);
                          else await pauseDownload(job.id);
                          onRefreshDownloads();
                        }}
                        className="p-2 rounded-lg bg-white/[0.08] hover:bg-white/[0.14] text-[#CBD5E1] transition-colors"
                        title={isPaused ? 'Resume' : 'Pause'}
                      >
                        {isPaused ? <Play className="w-3.5 h-3.5" /> : <Pause className="w-3.5 h-3.5" />}
                      </button>
                    )}

                    <button
                      type="button"
                      onClick={async () => {
                        await deleteDownload(job.id);
                        onRefreshDownloads();
                      }}
                      className="p-2 rounded-lg bg-rose-500/10 hover:bg-rose-500/20 text-rose-400 transition-colors"
                      title="Delete Download"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </button>
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </section>
    </div>
  );
}
