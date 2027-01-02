import { useMemo, useState } from 'react';
import { FolderPlus, Plus, Trash2, X } from 'lucide-react';
import type { Audiobook, UserCollection } from '../types/audiobook';
import { computeBayesianScore, computeCatalogMeanRating } from '../utils/rankings';
import { formatHoursOnly } from '../utils/formatters';
import { BookCard } from '../components/BookCard';

interface CollectionsViewProps {
  catalog: Audiobook[];
  collections: UserCollection[];
  selectedAsin: string | null;
  onSelectBook: (book: Audiobook) => void;
  onCreateCollection: (name: string, description: string) => string;
  onDeleteCollection: (collectionId: string) => void;
  onToggleBookInCollection: (collectionId: string, asin: string) => void;
  onOpenGraph: (book: Audiobook) => void;
}

export function CollectionsView({
  catalog,
  collections,
  selectedAsin,
  onSelectBook,
  onCreateCollection,
  onDeleteCollection,
  onToggleBookInCollection,
  onOpenGraph,
}: CollectionsViewProps) {
  const [activeId, setActiveId] = useState<string>(collections[0]?.id || '');
  const [creating, setCreating] = useState(false);
  const [newName, setNewName] = useState('');
  const [newDescription, setNewDescription] = useState('');
  const [formError, setFormError] = useState<string | null>(null);
  const [addPickerOpen, setAddPickerOpen] = useState(false);
  const [pickerQuery, setPickerQuery] = useState('');

  const activeCollection =
    collections.find((c) => c.id === activeId) || collections[0] || null;

  const globalMean = useMemo(() => computeCatalogMeanRating(catalog), [catalog]);

  const activeBooks = useMemo(() => {
    if (!activeCollection) return [];
    return activeCollection.asins
      .map((asin) => catalog.find((b) => b.asin === asin))
      .filter((b): b is Audiobook => Boolean(b));
  }, [activeCollection, catalog]);

  const collectionStats = useMemo(() => {
    const totalMinutes = activeBooks.reduce((sum, b) => sum + (b.lengthMinutes || 0), 0);
    const avgBayesian =
      activeBooks.length > 0
        ? activeBooks.reduce(
            (sum, b) => sum + computeBayesianScore(b.rating, b.numRatings, globalMean),
            0
          ) / activeBooks.length
        : 0;
    const uniqueNarrators = new Set(
      activeBooks.flatMap((b) => b.narrators.map((n) => n.name))
    ).size;
    return { totalMinutes, avgBayesian, uniqueNarrators };
  }, [activeBooks, globalMean]);

  const availableToAdd = useMemo(() => {
    if (!activeCollection) return [];
    const existing = new Set(activeCollection.asins);
    const q = pickerQuery.trim().toLowerCase();
    return catalog
      .filter((b) => !existing.has(b.asin))
      .filter((b) =>
        q
          ? b.title.toLowerCase().includes(q) ||
            b.authors.some((a) => a.name.toLowerCase().includes(q))
          : true
      )
      .slice(0, 12);
  }, [activeCollection, catalog, pickerQuery]);

  function handleSubmitCreate(e: React.FormEvent) {
    e.preventDefault();
    const trimmed = newName.trim();
    if (!trimmed) {
      setFormError('Enter a collection name before creating.');
      return;
    }
    const createdId = onCreateCollection(
      trimmed,
      newDescription.trim() || 'Custom audiobook research collection.'
    );
    setActiveId(createdId);
    setNewName('');
    setNewDescription('');
    setFormError(null);
    setCreating(false);
  }

  return (
    <div className="h-full flex flex-col lg:flex-row overflow-y-auto lg:overflow-hidden">
      {/* Left Collection Shelf Rail (Top panel on mobile) */}
      <aside
        aria-label="Collections list"
        className="w-full lg:w-[280px] shrink-0 lg:h-full border-b lg:border-b-0 lg:border-r border-white/[0.08] bg-[#0C101A] lg:overflow-y-auto p-4 space-y-5"
      >
        <div className="flex items-center justify-between">
          <h2 className="text-xs font-semibold text-[#EDF0F7]">Collections</h2>
          <button
            type="button"
            onClick={() => {
              setCreating((prev) => !prev);
              setFormError(null);
            }}
            className="inline-flex items-center gap-1 px-2.5 py-1 rounded-md bg-[#6366F1]/20 hover:bg-[#6366F1]/30 text-[#C7D2FE] text-xs font-medium transition-colors whitespace-nowrap shrink-0"
          >
            <FolderPlus className="w-3.5 h-3.5" />
            New
          </button>
        </div>

        {creating && (
          <form
            onSubmit={handleSubmitCreate}
            className="p-3 rounded-xl border border-white/[0.1] bg-[#121725] space-y-2.5"
          >
            <div>
              <label htmlFor="new-collection-name" className="block text-[11px] text-[#94A0B8] mb-1">
                Collection Title
              </label>
              <input
                id="new-collection-name"
                type="text"
                value={newName}
                onChange={(e) => {
                  setNewName(e.target.value);
                  setFormError(null);
                }}
                placeholder="e.g. Political Fantasy Epics"
                className="w-full px-2.5 py-1.5 rounded-lg bg-[#0B0F19] border border-white/[0.1] text-xs text-white focus:outline-none focus:border-[#818CF8]"
              />
            </div>
            <div>
              <label htmlFor="new-collection-desc" className="block text-[11px] text-[#94A0B8] mb-1">
                Description
              </label>
              <textarea
                id="new-collection-desc"
                rows={2}
                value={newDescription}
                onChange={(e) => setNewDescription(e.target.value)}
                placeholder="Scope or editorial thesis..."
                className="w-full px-2.5 py-1.5 rounded-lg bg-[#0B0F19] border border-white/[0.1] text-xs text-white focus:outline-none focus:border-[#818CF8] resize-none"
              />
            </div>
            {formError && <p className="text-[11px] text-[#FCA5A5]">{formError}</p>}
            <div className="flex items-center justify-end gap-2">
              <button
                type="button"
                onClick={() => setCreating(false)}
                className="px-2.5 py-1 text-xs text-[#8E9BB3] hover:text-white"
              >
                Cancel
              </button>
              <button
                type="submit"
                className="px-3 py-1 rounded-md bg-[#6366F1] hover:bg-[#5558E6] text-white text-xs font-medium"
              >
                Create
              </button>
            </div>
          </form>
        )}

        <div className="space-y-4">
          <div className="space-y-1">
            <p className="px-2 text-[11px] text-[#7D8AA3] font-medium">Personal Shelves</p>
            {collections
              .filter((c) => !c.isEditorial)
              .map((col) => {
                const active = activeCollection?.id === col.id;
                return (
                  <button
                    key={col.id}
                    type="button"
                    onClick={() => setActiveId(col.id)}
                    className={`w-full text-left px-3 py-2.5 rounded-lg transition-colors ${
                      active
                        ? 'bg-[#171F33] text-white border border-[#6366F1]/45'
                        : 'text-[#9AA6BD] hover:bg-white/[0.04] hover:text-white border border-transparent'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-medium truncate">{col.name}</span>
                      <span className="font-mono tabular-nums text-[11px] text-[#7D8AA3]">
                        {col.asins.length}
                      </span>
                    </div>
                  </button>
                );
              })}
          </div>

          <div className="space-y-1 pt-3 border-t border-white/[0.07]">
            <p className="px-2 text-[11px] text-[#7D8AA3] font-medium">Curated Editorial Themes</p>
            {collections
              .filter((c) => c.isEditorial)
              .map((col) => {
                const active = activeCollection?.id === col.id;
                return (
                  <button
                    key={col.id}
                    type="button"
                    onClick={() => setActiveId(col.id)}
                    className={`w-full text-left px-3 py-2.5 rounded-lg transition-colors ${
                      active
                        ? 'bg-[#171F33] text-white border border-[#6366F1]/45'
                        : 'text-[#9AA6BD] hover:bg-white/[0.04] hover:text-white border border-transparent'
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="text-xs font-medium truncate">{col.name}</span>
                      <span className="font-mono tabular-nums text-[11px] text-[#7D8AA3]">
                        {col.asins.length}
                      </span>
                    </div>
                  </button>
                );
              })}
          </div>
        </div>
      </aside>

      {/* Right Collection Workspace */}
      <div className="flex-1 min-w-0 lg:h-full lg:overflow-y-auto px-4 sm:px-6 lg:px-8 py-5 sm:py-6 space-y-6">
        {activeCollection ? (
          <>
            {/* Editorial Banner Header */}
            <div className="relative rounded-2xl overflow-hidden border border-white/[0.08] bg-[#101420] p-6 lg:p-8">
              {activeCollection.bannerImage && (
                <>
                  <img
                    src={activeCollection.bannerImage}
                    alt={activeCollection.name}
                    className="absolute inset-0 w-full h-full object-cover opacity-35"
                  />
                  <div
                    className="absolute inset-0 bg-gradient-to-r from-[#090C12]/95 via-[#090C12]/80 to-[#090C12]/45"
                    aria-hidden="true"
                  />
                </>
              )}

              <div className="relative z-10 flex flex-wrap items-end justify-between gap-6">
                <div className="space-y-2 max-w-2xl">
                  <p className="text-xs text-[#E5A93C] font-medium">
                    {activeCollection.isEditorial ? 'Curated Editorial Collection' : 'Personal Research Shelf'}
                  </p>
                  <h1 className="font-editorial text-2xl lg:text-3xl font-semibold text-white">
                    {activeCollection.name}
                  </h1>
                  <p className="text-sm text-[#B6C0D4] leading-relaxed">
                    {activeCollection.description}
                  </p>
                </div>

                <div className="flex items-center gap-2.5">
                  <button
                    type="button"
                    onClick={() => setAddPickerOpen((prev) => !prev)}
                    className="inline-flex items-center gap-1.5 px-3.5 py-2 rounded-lg bg-[#6366F1] hover:bg-[#5558E6] text-white text-xs font-medium transition-colors whitespace-nowrap shrink-0"
                  >
                    <Plus className="w-3.5 h-3.5" />
                    Add Titles
                  </button>
                  {!activeCollection.isEditorial && collections.filter((c) => !c.isEditorial).length > 1 && (
                    <button
                      type="button"
                      onClick={() => onDeleteCollection(activeCollection.id)}
                      aria-label={`Delete collection ${activeCollection.name}`}
                      className="p-2 rounded-lg border border-white/[0.1] bg-[#0D111C]/80 text-[#94A0B8] hover:text-[#FCA5A5] hover:border-[#DC2626]/40 transition-colors"
                    >
                      <Trash2 className="w-4 h-4" />
                    </button>
                  )}
                </div>
              </div>

              {/* Collection Analytics Strip */}
              <div className="relative z-10 mt-6 pt-5 border-t border-white/[0.08] grid grid-cols-2 sm:grid-cols-4 gap-4">
                <div>
                  <p className="text-[11px] text-[#8E9BB3]">Indexed Titles</p>
                  <p className="font-mono tabular-nums text-lg font-semibold text-white mt-0.5">
                    {activeBooks.length}
                  </p>
                </div>
                <div>
                  <p className="text-[11px] text-[#8E9BB3]">Combined Runtime</p>
                  <p className="font-mono tabular-nums text-lg font-semibold text-white mt-0.5">
                    {formatHoursOnly(collectionStats.totalMinutes)}
                  </p>
                </div>
                <div>
                  <p className="text-[11px] text-[#8E9BB3]">Mean Bayesian Score</p>
                  <p className="font-mono tabular-nums text-lg font-semibold text-[#E5A93C] mt-0.5">
                    {collectionStats.avgBayesian > 0 ? collectionStats.avgBayesian.toFixed(2) : '—'}
                  </p>
                </div>
                <div>
                  <p className="text-[11px] text-[#8E9BB3]">Unique Narrators</p>
                  <p className="font-mono tabular-nums text-lg font-semibold text-white mt-0.5">
                    {collectionStats.uniqueNarrators}
                  </p>
                </div>
              </div>
            </div>

            {/* Inline Add Title Drawer */}
            {addPickerOpen && (
              <div className="rounded-xl border border-white/[0.1] bg-[#111521] p-4 space-y-3">
                <div className="flex items-center justify-between gap-3">
                  <input
                    type="text"
                    value={pickerQuery}
                    onChange={(e) => setPickerQuery(e.target.value)}
                    placeholder="Filter titles to add into this collection..."
                    aria-label="Filter titles to add"
                    className="flex-1 px-3 py-1.5 rounded-lg bg-[#0A0E17] border border-white/[0.09] text-xs text-white placeholder-[#64708A] focus:outline-none focus:border-[#818CF8]"
                  />
                  <button
                    type="button"
                    onClick={() => setAddPickerOpen(false)}
                    aria-label="Close title picker"
                    className="p-1.5 text-[#8E9BB3] hover:text-white"
                  >
                    <X className="w-4 h-4" />
                  </button>
                </div>
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-2 max-h-52 overflow-y-auto">
                  {availableToAdd.map((book) => (
                    <button
                      key={book.asin}
                      type="button"
                      onClick={() => onToggleBookInCollection(activeCollection.id, book.asin)}
                      className="flex items-center justify-between gap-2 px-3 py-2 rounded-lg bg-[#0C101A] border border-white/[0.06] hover:border-[#6366F1]/45 text-left transition-colors"
                    >
                      <div className="min-w-0">
                        <p className="text-xs font-medium text-[#EDF0F7] truncate">{book.title}</p>
                        <p className="text-[11px] text-[#7D8AA3] truncate">
                          {book.authors[0]?.name}
                        </p>
                      </div>
                      <span className="text-xs text-[#A5B4FC] font-mono shrink-0">+ Add</span>
                    </button>
                  ))}
                </div>
              </div>
            )}

            {/* Books Inside Collection */}
            {activeBooks.length === 0 ? (
              <div className="rounded-xl border border-white/[0.08] bg-[#101420] px-6 py-14 text-center space-y-3">
                <h3 className="font-editorial text-lg font-semibold text-white">
                  This collection has no audiobooks yet
                </h3>
                <p className="text-xs text-[#8E9BB3] max-w-md mx-auto">
                  Add titles directly from the picker above or save any book from the Detail Inspector while exploring.
                </p>
                <button
                  type="button"
                  onClick={() => setAddPickerOpen(true)}
                  className="px-4 py-2 rounded-lg bg-[#6366F1] hover:bg-[#5558E6] text-white text-xs font-medium"
                >
                  Add First Audiobook
                </button>
              </div>
            ) : (
              <div className="space-y-3 pb-6">
                {activeBooks.map((book) => (
                  <div key={book.asin} className="relative group">
                    <BookCard
                      book={book}
                      variant="detailed"
                      selected={selectedAsin === book.asin}
                      saved
                      bayesianScore={computeBayesianScore(book.rating, book.numRatings, globalMean)}
                      onSelect={onSelectBook}
                      onToggleSave={() => onToggleBookInCollection(activeCollection.id, book.asin)}
                      onOpenGraph={onOpenGraph}
                    />
                  </div>
                ))}
              </div>
            )}
          </>
        ) : null}
      </div>
    </div>
  );
}
