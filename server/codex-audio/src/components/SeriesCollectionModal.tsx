import { useState, useEffect, useMemo } from 'react';
import { motion, AnimatePresence } from 'motion/react';
import {
  X,
  Layers,
  Sparkles,
  BookOpen,
  Check,
  CheckCheck,
  Search,
  Loader2,
  Trash2,
  ExternalLink,
  ChevronRight,
  Database,
  Hash,
  ShieldCheck,
} from 'lucide-react';
import {
  type KestrelBook,
  type LibexSeriesMatch,
  updateKestrelBook,
  matchBookLibex,
  searchLibexForBook,
} from '../services/kestrelApi';

interface SeriesCollectionModalProps {
  book: KestrelBook | null;
  existingSeriesNames: string[];
  isOpen: boolean;
  onClose: () => void;
  onSuccess: () => void;
}

export function SeriesCollectionModal({
  book,
  existingSeriesNames,
  isOpen,
  onClose,
  onSuccess,
}: SeriesCollectionModalProps) {
  const [seriesName, setSeriesName] = useState('');
  const [seriesPosition, setSeriesPosition] = useState<string>('');
  const [isChecked, setIsChecked] = useState(false);
  const [isSaving, setIsSaving] = useState(false);
  const [saveError, setSaveError] = useState<string | null>(null);

  // Libex search states
  const [isSearchingLibex, setIsSearchingLibex] = useState(false);
  const [libexResults, setLibexResults] = useState<LibexSeriesMatch[]>([]);
  const [libexSearched, setLibexSearched] = useState(false);
  const [customSearchQuery, setCustomSearchQuery] = useState('');

  // Initialize state when book changes
  useEffect(() => {
    if (book) {
      setSeriesName(book.series || '');
      setSeriesPosition(
        book.seriesPosition !== undefined && book.seriesPosition !== null
          ? String(book.seriesPosition)
          : ''
      );
      setIsChecked(Boolean(book.isChecked));
      setCustomSearchQuery(book.title);
      setLibexResults([]);
      setLibexSearched(false);
      setSaveError(null);
    }
  }, [book]);

  // Handle auto-detect search from LibexDB
  async function handleAutoDetect(queryOverride?: string) {
    if (!book) return;
    setIsSearchingLibex(true);
    setSaveError(null);
    try {
      const q = queryOverride || customSearchQuery || book.title;
      const results = await searchLibexForBook(q, book.author);
      setLibexResults(results);
      setLibexSearched(true);
    } catch (err: any) {
      setSaveError(err.message || 'LibexDB search failed');
    } finally {
      setIsSearchingLibex(false);
    }
  }

  // Apply series info from a Libex match
  function handleApplyMatch(match: LibexSeriesMatch) {
    if (match.seriesName) {
      setSeriesName(match.seriesName);
    }
    if (match.seriesPosition !== undefined && match.seriesPosition !== null) {
      setSeriesPosition(String(match.seriesPosition));
    }
  }

  // Full enrich via match-libex endpoint
  async function handleFullLibexEnrich(asin: string) {
    if (!book) return;
    setIsSaving(true);
    setSaveError(null);
    try {
      await matchBookLibex(book.id, asin);
      onSuccess();
      onClose();
    } catch (err: any) {
      setSaveError(err.message || 'Failed to match with LibexDB');
    } finally {
      setIsSaving(false);
    }
  }

  // Save manual updates
  async function handleSave() {
    if (!book) return;
    setIsSaving(true);
    setSaveError(null);

    const trimmedSeries = seriesName.trim();
    const parsedPos = seriesPosition.trim() ? parseFloat(seriesPosition.trim()) : null;

    try {
      await updateKestrelBook(book.id, {
        series: trimmedSeries,
        seriesPosition: parsedPos !== null && !isNaN(parsedPos) ? parsedPos : -1,
        isChecked: isChecked,
      });
      onSuccess();
      onClose();
    } catch (err: any) {
      setSaveError(err.message || 'Failed to update series');
    } finally {
      setIsSaving(false);
    }
  }

  // Remove book from series
  async function handleRemoveFromSeries() {
    if (!book) return;
    setIsSaving(true);
    setSaveError(null);

    try {
      await updateKestrelBook(book.id, {
        series: '',
        seriesPosition: -1,
      });
      onSuccess();
      onClose();
    } catch (err: any) {
      setSaveError(err.message || 'Failed to remove from series');
    } finally {
      setIsSaving(false);
    }
  }

  if (!isOpen || !book) return null;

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
          className="relative w-full max-w-2xl bg-[#0D111D] border border-white/[0.12] rounded-2xl shadow-2xl overflow-hidden z-10 flex flex-col max-h-[90vh]"
        >
          {/* Header */}
          <div className="px-6 py-4 border-b border-white/[0.08] flex items-center justify-between bg-[#111626]">
            <div className="flex items-center gap-2.5">
              <div className="p-2 rounded-lg bg-[#E5A93C]/10 text-[#E5A93C]">
                <Layers className="w-4 h-4" />
              </div>
              <div>
                <h3 className="text-sm font-semibold text-white">
                  Series & Collection Editor
                </h3>
                <p className="text-[11px] text-[#8E9BB3]">
                  Organize books into structured series or auto-detect with LibexDB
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

          {/* Body Content */}
          <div className="p-6 overflow-y-auto space-y-6">
            {/* Book Mini Banner */}
            <div className="flex items-start gap-4 p-3.5 rounded-xl border border-white/[0.08] bg-[#141A2D]/80">
              <img
                src={book.coverUrl || `/api/v1/books/${book.id}/cover`}
                alt=""
                className="w-16 h-16 rounded-lg object-cover border border-white/[0.1] shrink-0 shadow"
                onError={(e) => {
                  (e.currentTarget as HTMLImageElement).src =
                    '/src/assets/images/collection_reincarnation_1795360420801.jpg';
                }}
              />
              <div className="min-w-0 flex-1 space-y-1">
                <h4 className="text-sm font-semibold text-white truncate">
                  {book.title}
                </h4>
                <p className="text-xs text-[#8E9BB3] truncate">{book.author}</p>
                <div className="flex items-center gap-2 pt-0.5">
                  <span className="text-[10px] font-mono uppercase px-2 py-0.5 rounded bg-white/[0.07] text-[#CCD5E4]">
                    {book.format}
                  </span>
                  {book.series ? (
                    <span className="text-[11px] text-[#E5A93C] font-mono flex items-center gap-1">
                      <Check className="w-3 h-3" />
                      <span>
                        Series: <strong>{book.series}</strong> #{book.seriesPosition || 1}
                      </span>
                    </span>
                  ) : (
                    <span className="text-[11px] text-[#6B768F] font-mono">
                      Standalone (Unassigned)
                    </span>
                  )}
                  {isChecked && (
                    <span className="text-[10px] text-emerald-400 font-mono font-semibold flex items-center gap-1 bg-emerald-500/15 px-2 py-0.5 rounded border border-emerald-500/30">
                      <CheckCheck className="w-3 h-3" />
                      <span>Checked</span>
                    </span>
                  )}
                </div>
              </div>
            </div>

            {/* Error Message */}
            {saveError && (
              <div className="p-3 rounded-xl border border-red-500/20 bg-red-500/10 text-xs text-red-300">
                {saveError}
              </div>
            )}

            {/* Manual Form Fields */}
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-4">
              <div className="sm:col-span-2 space-y-1.5">
                <label className="block text-xs font-medium text-[#CCD5E4]">
                  Series / Collection Name
                </label>
                <input
                  type="text"
                  value={seriesName}
                  onChange={(e) => setSeriesName(e.target.value)}
                  placeholder="e.g. Cradle, The Ten Realms..."
                  className="w-full bg-[#101422] border border-white/[0.1] rounded-lg px-3 py-2 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C] transition-colors"
                />
              </div>

              <div className="space-y-1.5">
                <label className="block text-xs font-medium text-[#CCD5E4]">
                  Volume / Sequence #
                </label>
                <div className="relative">
                  <Hash className="w-3.5 h-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-[#6B768F]" />
                  <input
                    type="number"
                    step="any"
                    value={seriesPosition}
                    onChange={(e) => setSeriesPosition(e.target.value)}
                    placeholder="1, 2, 3..."
                    className="w-full bg-[#101422] border border-white/[0.1] rounded-lg pl-8 pr-3 py-2 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C] transition-colors"
                  />
                </div>
              </div>
            </div>

            {/* Existing Series Quick-Pills */}
            {existingSeriesNames.length > 0 && (
              <div className="space-y-1.5">
                <span className="text-[11px] text-[#8E9BB3]">
                  Quick-pick from your existing library series:
                </span>
                <div className="flex flex-wrap gap-1.5 max-h-24 overflow-y-auto pt-1">
                  {existingSeriesNames.map((name) => {
                    const isSelected = seriesName.trim().toLowerCase() === name.toLowerCase();
                    return (
                      <button
                        key={name}
                        type="button"
                        onClick={() => setSeriesName(name)}
                        className={`text-[11px] px-2.5 py-1 rounded-md border font-medium transition-colors ${
                          isSelected
                            ? 'bg-[#E5A93C] text-[#090C12] border-[#E5A93C]'
                            : 'bg-[#101422] border-white/[0.08] text-[#8E9BB3] hover:text-white hover:border-white/[0.18]'
                        }`}
                      >
                        {name}
                      </button>
                    );
                  })}
                </div>
              </div>
            )}

            {/* Check Authority / Lock Toggle (Check Method) */}
            <div
              onClick={() => setIsChecked(!isChecked)}
              className={`p-3.5 rounded-xl border transition-all cursor-pointer flex items-center justify-between gap-3 ${
                isChecked
                  ? 'bg-emerald-950/25 border-emerald-500/40 shadow-sm'
                  : 'bg-[#101422] border-white/[0.08] hover:border-white/[0.15]'
              }`}
            >
              <div className="flex items-center gap-3">
                <div
                  className={`p-2 rounded-lg transition-colors ${
                    isChecked
                      ? 'bg-emerald-500/20 text-emerald-400'
                      : 'bg-white/[0.05] text-[#8E9BB3]'
                  }`}
                >
                  <CheckCheck className="w-4 h-4" />
                </div>
                <div>
                  <div className="flex items-center gap-2">
                    <span className="text-xs font-semibold text-white">
                      Check Authority (Verified Sequence)
                    </span>
                    {isChecked ? (
                      <span className="px-1.5 py-0.5 rounded bg-emerald-500/20 text-emerald-400 text-[10px] font-mono font-bold">
                        CHECKED &amp; LOCKED
                      </span>
                    ) : (
                      <span className="px-1.5 py-0.5 rounded bg-white/[0.06] text-[#8E9BB3] text-[10px] font-mono">
                        UNCHECKED
                      </span>
                    )}
                  </div>
                  <p className="text-[11px] text-[#8E9BB3] leading-snug">
                    Confirm that this book &amp; sequence order are fundamentally correct. One-click auto-structuring will skip this book.
                  </p>
                </div>
              </div>

              <div
                className={`w-11 h-6 flex items-center rounded-full p-1 transition-colors shrink-0 ${
                  isChecked ? 'bg-emerald-500' : 'bg-white/[0.15]'
                }`}
              >
                <div
                  className={`bg-white w-4 h-4 rounded-full shadow-md transform transition-transform ${
                    isChecked ? 'translate-x-5' : 'translate-x-0'
                  }`}
                />
              </div>
            </div>

            {/* LIBEXDB AUTO-DETECTION SECTION */}
            <div className="p-4 rounded-xl border border-white/[0.09] bg-[#101422]/70 space-y-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <Sparkles className="w-4 h-4 text-[#E5A93C]" />
                  <span className="text-xs font-semibold text-white">
                    LibexDB Automatic Series Detection
                  </span>
                </div>

                <button
                  type="button"
                  disabled={isSearchingLibex}
                  onClick={() => handleAutoDetect()}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#E5A93C]/15 hover:bg-[#E5A93C]/25 text-[#E5A93C] text-xs font-semibold transition-colors disabled:opacity-50"
                >
                  {isSearchingLibex ? (
                    <Loader2 className="w-3.5 h-3.5 animate-spin" />
                  ) : (
                    <Sparkles className="w-3.5 h-3.5" />
                  )}
                  <span>{isSearchingLibex ? 'Checking Libex...' : 'Auto-Detect Series'}</span>
                </button>
              </div>

              {/* Custom search query input for LibexDB */}
              <div className="flex items-center gap-2">
                <div className="relative flex-1">
                  <Search className="w-3.5 h-3.5 absolute left-3 top-1/2 -translate-y-1/2 text-[#6B768F]" />
                  <input
                    type="text"
                    value={customSearchQuery}
                    onChange={(e) => setCustomSearchQuery(e.target.value)}
                    placeholder="Search LibexDB catalog title or author..."
                    onKeyDown={(e) => e.key === 'Enter' && handleAutoDetect(customSearchQuery)}
                    className="w-full bg-[#0C101A] border border-white/[0.08] rounded-lg pl-8 pr-3 py-1.5 text-xs text-white placeholder-[#5B667E] focus:outline-none focus:border-[#E5A93C]"
                  />
                </div>
                <button
                  type="button"
                  disabled={isSearchingLibex || !customSearchQuery.trim()}
                  onClick={() => handleAutoDetect(customSearchQuery)}
                  className="px-3 py-1.5 rounded-lg bg-white/[0.08] hover:bg-white/[0.14] text-xs text-white transition-colors"
                >
                  Search
                </button>
              </div>

              {/* Libex Search Results List */}
              {libexSearched && (
                <div className="space-y-2 pt-2">
                  <span className="text-[11px] text-[#8E9BB3]">
                    {libexResults.length === 0
                      ? 'No matching series found in LibexDB for this query.'
                      : `Found ${libexResults.length} potential LibexDB matches:`}
                  </span>

                  <div className="space-y-2 max-h-56 overflow-y-auto pr-1">
                    {libexResults.map((match) => (
                      <div
                        key={match.asin}
                        className="p-3 rounded-lg border border-white/[0.07] bg-[#0C101A] hover:border-[#E5A93C]/40 transition-colors flex items-center justify-between gap-3"
                      >
                        <div className="flex items-center gap-3 min-w-0">
                          <img
                            src={match.coverUrl}
                            alt=""
                            className="w-10 h-10 rounded object-cover shrink-0 border border-white/[0.1]"
                            onError={(e) => {
                              (e.currentTarget as HTMLImageElement).style.display = 'none';
                            }}
                          />
                          <div className="min-w-0 space-y-0.5">
                            <p className="text-xs font-semibold text-white truncate">
                              {match.title}
                            </p>
                            <p className="text-[11px] text-[#8E9BB3] truncate">
                              {match.author}
                            </p>
                            {match.seriesName ? (
                              <span className="inline-block text-[10px] font-mono text-[#E5A93C] font-semibold bg-[#E5A93C]/10 px-1.5 py-0.5 rounded">
                                Series: {match.seriesName} #{match.seriesPosition || 1}
                              </span>
                            ) : (
                              <span className="text-[10px] text-[#6B768F] font-mono">
                                No series tag
                              </span>
                            )}
                          </div>
                        </div>

                        <div className="flex items-center gap-2 shrink-0">
                          {match.seriesName && (
                            <button
                              type="button"
                              onClick={() => handleApplyMatch(match)}
                              className="px-2.5 py-1 rounded bg-[#E5A93C] hover:bg-[#F3B749] text-[11px] font-bold text-[#090C12] transition-colors shadow"
                            >
                              Use Series
                            </button>
                          )}
                          <button
                            type="button"
                            disabled={isSaving}
                            onClick={() => handleFullLibexEnrich(match.asin)}
                            title="Sync all metadata, cover, and series from LibexDB"
                            className="px-2 py-1 rounded bg-white/[0.08] hover:bg-white/[0.15] text-[11px] text-white transition-colors"
                          >
                            Full Sync
                          </button>
                        </div>
                      </div>
                    ))}
                  </div>
                </div>
              )}
            </div>
          </div>

          {/* Modal Footer */}
          <div className="px-6 py-4 border-t border-white/[0.08] bg-[#111626] flex items-center justify-between">
            <div>
              {book.series && (
                <button
                  type="button"
                  disabled={isSaving}
                  onClick={handleRemoveFromSeries}
                  className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg text-xs font-medium text-red-400 hover:text-red-300 hover:bg-red-500/10 transition-colors disabled:opacity-50"
                >
                  <Trash2 className="w-3.5 h-3.5" />
                  <span>Remove from Series</span>
                </button>
              )}
            </div>

            <div className="flex items-center gap-3">
              <button
                type="button"
                onClick={onClose}
                className="px-4 py-2 rounded-lg bg-white/[0.08] hover:bg-white/[0.14] text-xs font-semibold text-white transition-colors"
              >
                Cancel
              </button>

              <button
                type="button"
                disabled={isSaving}
                onClick={handleSave}
                className="inline-flex items-center gap-1.5 px-5 py-2 rounded-lg bg-[#E5A93C] hover:bg-[#F3B749] text-xs font-bold text-[#090C12] transition-colors shadow-lg shadow-[#E5A93C]/20 disabled:opacity-50"
              >
                {isSaving ? (
                  <Loader2 className="w-3.5 h-3.5 animate-spin" />
                ) : (
                  <Check className="w-3.5 h-3.5" />
                )}
                <span>{isSaving ? 'Saving...' : 'Save Series'}</span>
              </button>
            </div>
          </div>
        </motion.div>
      </div>
    </AnimatePresence>
  );
}
