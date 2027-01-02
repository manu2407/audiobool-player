import { useMemo, useState } from 'react';
import { ArrowUpDown, Download, Globe, Loader2, Search, SlidersHorizontal } from 'lucide-react';
import type { Audiobook } from '../types/audiobook';
import { computeBayesianScore, computeCatalogMeanRating } from '../utils/rankings';
import {
  formatCompactNumber,
  formatDuration,
  formatReleaseYear,
  getPrimaryGenres,
} from '../utils/formatters';
import { searchLibexLive } from '../services/libexApi';

interface CatalogueViewProps {
  catalog: Audiobook[];
  selectedAsin: string | null;
  onSelectBook: (book: Audiobook) => void;
  onMergeLiveBooks: (books: Audiobook[]) => void;
}

type SortKey =
  | 'title'
  | 'author'
  | 'narrator'
  | 'rating'
  | 'bayesian'
  | 'numRatings'
  | 'lengthMinutes'
  | 'releaseDate';

type OptionalColumn = 'asin' | 'series' | 'genre' | 'publisher' | 'region' | 'flags';

export function CatalogueView({
  catalog,
  selectedAsin,
  onSelectBook,
  onMergeLiveBooks,
}: CatalogueViewProps) {
  const [quickFilter, setQuickFilter] = useState('');
  const [sortKey, setSortKey] = useState<SortKey>('bayesian');
  const [sortDir, setSortDir] = useState<'asc' | 'desc'>('desc');
  const [visibleCols, setVisibleCols] = useState<Set<OptionalColumn>>(
    () => new Set<OptionalColumn>(['series', 'genre'])
  );
  const [colMenuOpen, setColMenuOpen] = useState(false);
  const [apiLoading, setApiLoading] = useState(false);
  const [apiMessage, setApiMessage] = useState<string | null>(null);

  const globalMean = useMemo(() => computeCatalogMeanRating(catalog), [catalog]);

  const rows = useMemo(() => {
    const q = quickFilter.trim().toLowerCase();
    const filtered = catalog.filter((b) => {
      if (!q) return true;
      const hay = `${b.asin} ${b.title} ${b.authors.map((a) => a.name).join(' ')} ${b.narrators
        .map((n) => n.name)
        .join(' ')} ${b.series.map((s) => s.name).join(' ')} ${b.publisher || ''} ${b.genres
        .map((g) => g.name)
        .join(' ')}`.toLowerCase();
      return hay.includes(q);
    });

    const mapped = filtered.map((book) => ({
      book,
      bayesian: computeBayesianScore(book.rating, book.numRatings, globalMean),
    }));

    mapped.sort((a, b) => {
      const mul = sortDir === 'asc' ? 1 : -1;
      switch (sortKey) {
        case 'title':
          return mul * a.book.title.localeCompare(b.book.title);
        case 'author':
          return (
            mul *
            (a.book.authors[0]?.name || '').localeCompare(b.book.authors[0]?.name || '')
          );
        case 'narrator':
          return (
            mul *
            (a.book.narrators[0]?.name || '').localeCompare(b.book.narrators[0]?.name || '')
          );
        case 'rating':
          return mul * ((a.book.rating || 0) - (b.book.rating || 0));
        case 'bayesian':
          return mul * (a.bayesian - b.bayesian);
        case 'numRatings':
          return mul * (a.book.numRatings - b.book.numRatings);
        case 'lengthMinutes':
          return mul * ((a.book.lengthMinutes || 0) - (b.book.lengthMinutes || 0));
        case 'releaseDate': {
          const da = a.book.releaseDate ? Date.parse(a.book.releaseDate) : 0;
          const db = b.book.releaseDate ? Date.parse(b.book.releaseDate) : 0;
          return mul * (da - db);
        }
      }
    });

    return mapped;
  }, [catalog, quickFilter, sortKey, sortDir, globalMean]);

  function handleSort(key: SortKey) {
    if (sortKey === key) {
      setSortDir((d) => (d === 'asc' ? 'desc' : 'asc'));
    } else {
      setSortKey(key);
      setSortDir(key === 'title' || key === 'author' || key === 'narrator' ? 'asc' : 'desc');
    }
  }

  function toggleCol(col: OptionalColumn) {
    setVisibleCols((prev) => {
      const next = new Set(prev);
      if (next.has(col)) next.delete(col);
      else next.add(col);
      return next;
    });
  }

  async function handleFetchMoreLive(e: React.FormEvent) {
    e.preventDefault();
    const trimmed = quickFilter.trim();
    if (!trimmed) return;
    setApiLoading(true);
    setApiMessage(null);
    try {
      const books = await searchLibexLive({ q: trimmed, limit: 24 });
      if (books.length > 0) {
        onMergeLiveBooks(books);
        setApiMessage(`Loaded ${books.length} records from libexdb.com for "${trimmed}".`);
      } else {
        setApiMessage(`No additional LibexDB records returned for "${trimmed}".`);
      }
    } catch {
      setApiMessage('Failed to query live LibexDB API.');
    } finally {
      setApiLoading(false);
    }
  }

  function handleExportCsv() {
    const header = [
      'ASIN',
      'Title',
      'Author',
      'Narrator',
      'Series',
      'Primary Genre',
      'Bayesian Score',
      'Raw Rating',
      'Ratings Count',
      'Runtime (min)',
      'Release Year',
      'Region',
    ];
    const csvRows = [
      header.join(','),
      ...rows.map(({ book, bayesian }) =>
        [
          book.asin,
          `"${book.title.replace(/"/g, '""')}"`,
          `"${book.authors.map((a) => a.name).join('; ').replace(/"/g, '""')}"`,
          `"${book.narrators.map((n) => n.name).join('; ').replace(/"/g, '""')}"`,
          `"${book.series.map((s) => s.name).join('; ').replace(/"/g, '""')}"`,
          `"${(getPrimaryGenres(book)[0] || '').replace(/"/g, '""')}"`,
          bayesian.toFixed(3),
          book.rating ?? '',
          book.numRatings,
          book.lengthMinutes ?? '',
          formatReleaseYear(book.releaseDate),
          book.region,
        ].join(',')
      ),
    ];
    const blob = new Blob([csvRows.join('\n')], { type: 'text/csv;charset=utf-8;' });
    const url = URL.createObjectURL(blob);
    const link = document.createElement('a');
    link.href = url;
    link.download = 'libexdb-catalogue.csv';
    link.click();
    URL.revokeObjectURL(url);
  }

  return (
    <div className="h-full flex flex-col overflow-hidden px-4 sm:px-6 py-4 sm:py-5 space-y-4">
      {/* Top Toolbar */}
      <div className="flex flex-wrap items-center justify-between gap-3 sm:gap-4 shrink-0">
        <div>
          <h1 className="font-editorial text-2xl font-semibold text-white">
            Metadata Catalogue
          </h1>
          <p className="text-xs text-[#8E9BB3] mt-0.5 font-mono tabular-nums">
            Showing {rows.length} of {catalog.length} loaded audiobook records · Tap any row to inspect
          </p>
        </div>

        <div className="flex flex-wrap items-center gap-2 w-full sm:w-auto">
          <form onSubmit={handleFetchMoreLive} className="flex items-center gap-2 w-full sm:w-auto">
            <div className="relative flex-1 sm:w-72 min-w-0">
              <Search className="w-3.5 h-3.5 text-[#7D8AA3] absolute left-3 top-1/2 -translate-y-1/2" />
              <input
                type="text"
                value={quickFilter}
                onChange={(e) => setQuickFilter(e.target.value)}
                placeholder="Filter table or query LibexDB..."
                aria-label="Filter catalogue table"
                className="w-full pl-8 pr-3 py-1.5 rounded-lg bg-[#111521] border border-white/[0.09] text-xs text-white placeholder-[#64708A] focus:outline-none focus:border-[#818CF8]"
              />
            </div>
            <button
              type="submit"
              disabled={apiLoading || !quickFilter.trim()}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg bg-[#6366F1] hover:bg-[#5558E6] disabled:opacity-45 text-white text-xs font-medium whitespace-nowrap shrink-0"
            >
              {apiLoading ? (
                <Loader2 className="w-3.5 h-3.5 animate-spin" />
              ) : (
                <Globe className="w-3.5 h-3.5" />
              )}
              Fetch Live
            </button>
          </form>

          <div className="relative">
            <button
              type="button"
              onClick={() => setColMenuOpen((prev) => !prev)}
              aria-expanded={colMenuOpen}
              className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-white/[0.1] bg-[#111521] text-xs text-[#CBD5E1] hover:text-white whitespace-nowrap shrink-0"
            >
              <SlidersHorizontal className="w-3.5 h-3.5" />
              Columns
            </button>
            {colMenuOpen && (
              <div className="absolute right-0 mt-2 w-48 rounded-xl border border-white/[0.12] bg-[#121726] p-2 shadow-2xl z-30 space-y-1">
                {(
                  [
                    ['asin', 'ASIN'],
                    ['series', 'Series'],
                    ['genre', 'Primary Genre'],
                    ['publisher', 'Publisher'],
                    ['region', 'Region'],
                    ['flags', 'Edition Flags'],
                  ] as Array<[OptionalColumn, string]>
                ).map(([colKey, label]) => (
                  <label
                    key={colKey}
                    className="flex items-center gap-2 px-2 py-1.5 rounded hover:bg-white/[0.05] text-xs text-[#CBD5E1] cursor-pointer"
                  >
                    <input
                      type="checkbox"
                      checked={visibleCols.has(colKey)}
                      onChange={() => toggleCol(colKey)}
                      className="accent-[#6366F1]"
                    />
                    {label}
                  </label>
                ))}
              </div>
            )}
          </div>

          <button
            type="button"
            onClick={handleExportCsv}
            className="inline-flex items-center gap-1.5 px-3 py-1.5 rounded-lg border border-white/[0.1] bg-[#111521] text-xs text-[#CBD5E1] hover:text-white whitespace-nowrap shrink-0"
          >
            <Download className="w-3.5 h-3.5" />
            Export CSV
          </button>
        </div>
      </div>

      {apiMessage && (
        <div className="px-3.5 py-2 rounded-lg bg-[#141A2C] border border-[#6366F1]/30 text-xs text-[#CBD5E1] shrink-0">
          {apiMessage}
        </div>
      )}

      {/* High-Density Data Grid */}
      <div className="flex-1 min-h-0 rounded-xl border border-white/[0.08] bg-[#0F131F] overflow-auto">
        <table className="w-full text-left border-collapse">
          <thead className="sticky top-0 z-10 bg-[#121726] border-b border-white/[0.08] text-[11px] font-medium text-[#8E9BB3]">
            <tr>
              {visibleCols.has('asin') && <th className="py-2.5 pl-4 pr-2 font-mono">ASIN</th>}
              <th className="py-2.5 px-3">
                <button
                  type="button"
                  onClick={() => handleSort('title')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Title <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              <th className="py-2.5 px-3">
                <button
                  type="button"
                  onClick={() => handleSort('author')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Author <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              <th className="py-2.5 px-3">
                <button
                  type="button"
                  onClick={() => handleSort('narrator')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Narrator <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              {visibleCols.has('series') && <th className="py-2.5 px-3">Series</th>}
              {visibleCols.has('genre') && <th className="py-2.5 px-3">Genre</th>}
              {visibleCols.has('publisher') && <th className="py-2.5 px-3">Publisher</th>}
              <th className="py-2.5 px-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('bayesian')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Bayesian <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              <th className="py-2.5 px-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('rating')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Rating <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              <th className="py-2.5 px-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('numRatings')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Ratings <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              <th className="py-2.5 px-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('lengthMinutes')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Length <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              <th className="py-2.5 px-3 text-right">
                <button
                  type="button"
                  onClick={() => handleSort('releaseDate')}
                  className="inline-flex items-center gap-1 hover:text-white"
                >
                  Year <ArrowUpDown className="w-3 h-3" />
                </button>
              </th>
              {visibleCols.has('region') && <th className="py-2.5 px-3 text-right">Reg</th>}
              {visibleCols.has('flags') && <th className="py-2.5 pl-3 pr-4 text-right">Flags</th>}
            </tr>
          </thead>

          <tbody className="divide-y divide-white/[0.045] text-xs">
            {rows.map(({ book, bayesian }) => {
              const selected = selectedAsin === book.asin;
              const flags = [
                book.whisperSync ? 'WS' : null,
                book.hasPdf ? 'PDF' : null,
                book.explicit ? 'EXP' : null,
              ]
                .filter(Boolean)
                .join(' · ');

              return (
                <tr
                  key={book.asin}
                  onClick={() => onSelectBook(book)}
                  className={`h-[38px] cursor-pointer transition-colors ${
                    selected ? 'bg-[#19223B]' : 'hover:bg-white/[0.035]'
                  }`}
                >
                  {visibleCols.has('asin') && (
                    <td className="py-2 pl-4 pr-2 font-mono text-[11px] text-[#7D8AA3] whitespace-nowrap">
                      {book.asin}
                    </td>
                  )}
                  <td className="py-2 px-3 max-w-[260px]">
                    <button
                      type="button"
                      onClick={(e) => {
                        e.stopPropagation();
                        onSelectBook(book);
                      }}
                      className="font-medium text-[#F3F5FA] hover:text-[#A5B4FC] truncate block max-w-full text-left"
                    >
                      {book.title}
                    </button>
                  </td>
                  <td className="py-2 px-3 text-[#B6C0D4] max-w-[160px] truncate">
                    {book.authors.map((a) => a.name).join(', ') || '—'}
                  </td>
                  <td className="py-2 px-3 text-[#94A0B8] max-w-[150px] truncate">
                    {book.narrators.map((n) => n.name).join(', ') || '—'}
                  </td>
                  {visibleCols.has('series') && (
                    <td className="py-2 px-3 text-[#A5B4FC] max-w-[170px] truncate">
                      {book.series[0]
                        ? `${book.series[0].name}${
                            book.series[0].position ? ` #${book.series[0].position}` : ''
                          }`
                        : '—'}
                    </td>
                  )}
                  {visibleCols.has('genre') && (
                    <td className="py-2 px-3 text-[#8E9BB3] max-w-[150px] truncate">
                      {getPrimaryGenres(book)[0] || '—'}
                    </td>
                  )}
                  {visibleCols.has('publisher') && (
                    <td className="py-2 px-3 text-[#8E9BB3] max-w-[150px] truncate">
                      {book.publisher || '—'}
                    </td>
                  )}
                  <td className="py-2 px-3 text-right font-mono tabular-nums font-medium text-[#E5A93C]">
                    {bayesian.toFixed(2)}
                  </td>
                  <td className="py-2 px-3 text-right font-mono tabular-nums text-[#EDF0F7]">
                    {book.rating ? book.rating.toFixed(2) : '—'}
                  </td>
                  <td className="py-2 px-3 text-right font-mono tabular-nums text-[#94A0B8]">
                    {formatCompactNumber(book.numRatings)}
                  </td>
                  <td className="py-2 px-3 text-right font-mono tabular-nums text-[#94A0B8] whitespace-nowrap">
                    {formatDuration(book.lengthMinutes)}
                  </td>
                  <td className="py-2 px-3 text-right font-mono tabular-nums text-[#7D8AA3]">
                    {formatReleaseYear(book.releaseDate)}
                  </td>
                  {visibleCols.has('region') && (
                    <td className="py-2 px-3 text-right font-mono uppercase text-[11px] text-[#7D8AA3]">
                      {book.region}
                    </td>
                  )}
                  {visibleCols.has('flags') && (
                    <td className="py-2 pl-3 pr-4 text-right font-mono text-[11px] text-[#7D8AA3] whitespace-nowrap">
                      {flags || '—'}
                    </td>
                  )}
                </tr>
              );
            })}
          </tbody>
        </table>
      </div>
    </div>
  );
}
