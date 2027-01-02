import { useCallback, useEffect, useMemo, useState } from 'react';
import { AnimatePresence, MotionConfig, motion } from 'motion/react';
import {
  Compass,
  Database,
  Download,
  GitFork,
  HardDrive,
  Info,
  Layers,
  Menu,
  PanelLeftClose,
  PanelLeftOpen,
  PanelRight,
  Search,
  Smartphone,
  Trophy,
  X,
} from 'lucide-react';
import {
  BACKDROP_ENTER,
  BACKDROP_EXIT,
  SPRING_GENTLE,
  SPRING_SNAPPY,
  SUBTLE_EXIT,
} from './utils/motion';
import seedBooksRaw from './data/seedCatalog.json';
import { buildDefaultCollections } from './data/editorialContent';
import type {
  Audiobook,
  DestinationId,
  ExploreFilters,
  LibexStats,
  RecentQuery,
  UserCollection,
} from './types/audiobook';
import { DEFAULT_EXPLORE_FILTERS } from './utils/rankings';
import { fetchLibexNewReleases, fetchLibexStats } from './services/libexApi';
import { BookInspector } from './components/BookInspector';
import { TitlePreviewModal } from './components/TitlePreviewModal';
import { CommandPalette } from './components/CommandPalette';
import { DiscoverView, type ExploreJumpTarget } from './views/DiscoverView';
import { ExploreView, type ExploreHubTab } from './views/ExploreView';
import { CollectionsView } from './views/CollectionsView';
import { RankingsView } from './views/RankingsView';
import { RelationshipsView } from './views/RelationshipsView';
import { CatalogueView } from './views/CatalogueView';
import { LibraryView } from './views/LibraryView';
import { LibraryInfoView } from './views/LibraryInfoView';
import { GetAppView } from './views/GetAppView';
import { DownloaderView } from './views/DownloaderView';
import { PlayerBar } from './components/PlayerBar';
import {
  fetchKestrelBooks,
  fetchKestrelDownloads,
  fetchKestrelHealth,
  searchAndAcquireBook,
  type KestrelBook,
  type KestrelDownloadJob,
  type KestrelHealth,
} from './services/kestrelApi';

const STORAGE_COLLECTIONS_KEY = 'libexdb_collections_v1';
const STORAGE_RECENT_BOOKS_KEY = 'libexdb_recent_books_v1';
const STORAGE_RECENT_QUERIES_KEY = 'libexdb_recent_queries_v1';
const STORAGE_SIDEBAR_COLLAPSED_KEY = 'libexdb_sidebar_collapsed_v1';

const SEED_BOOKS: Audiobook[] = (seedBooksRaw as Audiobook[]).map((b) => ({
  ...b,
  authors: Array.from(
    new Map(
      b.authors.map((a) => [a.name.trim().toLowerCase(), { ...a, name: a.name.trim() }])
    ).values()
  ),
  narrators: Array.from(
    new Map(
      b.narrators.map((n) => [n.name.trim().toLowerCase(), { name: n.name.trim() }])
    ).values()
  ),
  genres: Array.from(
    new Map(
      b.genres.map((g) => [g.name.trim().toLowerCase(), { ...g, name: g.name.trim() }])
    ).values()
  ),
}));

const NAV_ITEMS: Array<{
  id: DestinationId;
  label: string;
  shortcut: string;
  section: 'stream' | 'studio';
}> = [
  { id: 'discover', label: 'Discover', shortcut: '1', section: 'stream' },
  { id: 'explore', label: 'Explore', shortcut: '2', section: 'stream' },
  { id: 'library', label: 'My Library', shortcut: '3', section: 'stream' },
  { id: 'downloads', label: 'Downloader', shortcut: '4', section: 'stream' },
  { id: 'collections', label: 'My Lists', shortcut: '5', section: 'stream' },
  { id: 'rankings', label: 'Rankings', shortcut: '6', section: 'studio' },
  { id: 'relationships', label: 'Relationships', shortcut: '7', section: 'studio' },
  { id: 'catalogue', label: 'Catalogue', shortcut: '8', section: 'studio' },
  { id: 'info', label: 'Library Info', shortcut: '9', section: 'studio' },
  { id: 'app', label: 'Android App', shortcut: '0', section: 'studio' },
];

function getInitialDestination(): DestinationId {
  try {
    const p = window.location.pathname.replace(/^\//, '').toLowerCase();
    if (
      [
        'discover',
        'explore',
        'library',
        'downloads',
        'collections',
        'rankings',
        'relationships',
        'catalogue',
        'info',
        'app',
      ].includes(p)
    ) {
      return p as DestinationId;
    }
  } catch {}
  return 'discover';
}

function loadFromStorage<T>(key: string, fallback: T): T {
  try {
    const raw = window.localStorage.getItem(key);
    if (!raw) return fallback;
    return JSON.parse(raw) as T;
  } catch {
    return fallback;
  }
}

export default function App() {
  const [destination, setDestination] = useState<DestinationId>(getInitialDestination);
  const [catalog, setCatalog] = useState<Audiobook[]>(SEED_BOOKS);
  const [newReleases, setNewReleases] = useState<Audiobook[]>([]);
  const [stats, setStats] = useState<LibexStats | null>(null);

  // Kestrel Server Streaming & Download States
  const [kestrelBooks, setKestrelBooks] = useState<KestrelBook[]>([]);
  const [kestrelDownloads, setKestrelDownloads] = useState<KestrelDownloadJob[]>([]);
  const [kestrelHealth, setKestrelHealth] = useState<KestrelHealth | null>(null);
  const [activePlayingBook, setActivePlayingBook] = useState<KestrelBook | null>(null);
  const [downloaderQuery, setDownloaderQuery] = useState<string>(() => {
    try {
      const sp = new URLSearchParams(window.location.search);
      return sp.get('q') || '';
    } catch {
      return '';
    }
  });

  const [exploreFilters, setExploreFilters] = useState<ExploreFilters>(DEFAULT_EXPLORE_FILTERS);
  const [exploreHubState, setExploreHubState] = useState<{
    tab: ExploreHubTab;
    moodId: string | null;
    narratorName: string | null;
    seriesName: string | null;
  }>({ tab: 'browse', moodId: null, narratorName: null, seriesName: null });

  const [selectedBookAsin, setSelectedBookAsin] = useState<string | null>(null);
  const [previewBookAsin, setPreviewBookAsin] = useState<string | null>(null);
  const [graphFocusAsin, setGraphFocusAsin] = useState<string>(SEED_BOOKS[0]?.asin || '');
  const [commandOpen, setCommandOpen] = useState(false);
  const [mobileMenuOpen, setMobileMenuOpen] = useState(false);
  const [sidebarCollapsed, setSidebarCollapsed] = useState<boolean>(() =>
    loadFromStorage<boolean>(STORAGE_SIDEBAR_COLLAPSED_KEY, false)
  );

  const [collections, setCollections] = useState<UserCollection[]>(() =>
    loadFromStorage<UserCollection[]>(STORAGE_COLLECTIONS_KEY, buildDefaultCollections(SEED_BOOKS))
  );

  const [recentAsins, setRecentAsins] = useState<string[]>(() =>
    loadFromStorage<string[]>(
      STORAGE_RECENT_BOOKS_KEY,
      SEED_BOOKS.slice(0, 4).map((b) => b.asin)
    )
  );

  const [, setRecentQueries] = useState<RecentQuery[]>(() =>
    loadFromStorage<RecentQuery[]>(STORAGE_RECENT_QUERIES_KEY, [])
  );

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_COLLECTIONS_KEY, JSON.stringify(collections));
    } catch {
      // ignore
    }
  }, [collections]);

  useEffect(() => {
    try {
      window.localStorage.setItem(STORAGE_RECENT_BOOKS_KEY, JSON.stringify(recentAsins));
    } catch {
      // ignore
    }
  }, [recentAsins]);

  useEffect(() => {
    try {
      window.localStorage.setItem(
        STORAGE_SIDEBAR_COLLAPSED_KEY,
        JSON.stringify(sidebarCollapsed)
      );
    } catch {
      // ignore
    }
  }, [sidebarCollapsed]);

  useEffect(() => {
    try {
      const currentPath = window.location.pathname.replace(/^\//, '').toLowerCase();
      if (currentPath !== destination) {
        window.history.pushState(null, '', `/${destination}`);
      }
    } catch {}
  }, [destination]);

  useEffect(() => {
    function handlePopState() {
      setDestination(getInitialDestination());
    }
    window.addEventListener('popstate', handlePopState);
    return () => window.removeEventListener('popstate', handlePopState);
  }, []);

  const mergeLiveBooks = useCallback((incoming: Audiobook[]) => {
    if (!incoming || incoming.length === 0) return;
    setCatalog((prev) => {
      const map = new Map<string, Audiobook>();
      prev.forEach((b) => map.set(b.asin, b));
      incoming.forEach((b) => {
        if (b.asin) {
          const existing = map.get(b.asin);
          map.set(b.asin, existing ? { ...existing, ...b } : b);
        }
      });
      return Array.from(map.values());
    });
  }, []);

  useEffect(() => {
    let active = true;
    fetchLibexStats().then((data) => {
      if (active && data) setStats(data);
    });
    fetchLibexNewReleases('us', 12).then((books) => {
      if (active && books.length > 0) {
        setNewReleases(books);
        mergeLiveBooks(books);
      }
    });
    return () => {
      active = false;
    };
  }, [mergeLiveBooks]);

  const refreshKestrelData = useCallback(async () => {
    const [books, dl, hl] = await Promise.all([
      fetchKestrelBooks(),
      fetchKestrelDownloads(),
      fetchKestrelHealth(),
    ]);
    setKestrelBooks(books);
    setKestrelDownloads(dl);
    setKestrelHealth(hl);
  }, []);

  useEffect(() => {
    refreshKestrelData();
    const interval = setInterval(() => {
      fetchKestrelDownloads().then(setKestrelDownloads);
      fetchKestrelHealth().then(setKestrelHealth);
    }, 4000);
    return () => clearInterval(interval);
  }, [refreshKestrelData]);

  const findMatchingKestrelBook = useCallback(
    (book: Audiobook | null): KestrelBook | undefined => {
      if (!book) return undefined;
      const bTitle = book.title.toLowerCase().trim();
      return kestrelBooks.find((kb) => {
        const kbTitle = kb.title.toLowerCase().trim();
        return kbTitle === bTitle || kbTitle.includes(bTitle) || bTitle.includes(kbTitle);
      });
    },
    [kestrelBooks]
  );

  useEffect(() => {
    function onKeyDown(e: KeyboardEvent) {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setCommandOpen((prev) => !prev);
        return;
      }

      const target = e.target as HTMLElement | null;
      const isTyping =
        target &&
        (target.tagName === 'INPUT' ||
          target.tagName === 'TEXTAREA' ||
          target.tagName === 'SELECT' ||
          target.isContentEditable);
      if (isTyping || e.metaKey || e.ctrlKey || e.altKey) return;

      if (e.key === '[') {
        setSidebarCollapsed((prev) => !prev);
        return;
      }

      const idx = Number(e.key) - 1;
      if (idx >= 0 && idx < NAV_ITEMS.length) {
        setDestination(NAV_ITEMS[idx].id);
      }
    }
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, []);

  const selectedBook = useMemo(
    () => (selectedBookAsin ? catalog.find((b) => b.asin === selectedBookAsin) || null : null),
    [catalog, selectedBookAsin]
  );

  const previewBook = useMemo(
    () => (previewBookAsin ? catalog.find((b) => b.asin === previewBookAsin) || null : null),
    [catalog, previewBookAsin]
  );

  const savedAsins = useMemo(() => {
    const set = new Set<string>();
    collections.forEach((col) => {
      if (!col.isEditorial) {
        col.asins.forEach((a) => set.add(a));
      }
    });
    return set;
  }, [collections]);

  const recordViewed = useCallback((asin: string) => {
    setRecentAsins((prev) => [asin, ...prev.filter((a) => a !== asin)].slice(0, 12));
  }, []);

  const handleSelectInspector = useCallback(
    (book: Audiobook) => {
      setSelectedBookAsin(book.asin);
      recordViewed(book.asin);
    },
    [recordViewed]
  );

  const handleOpenPreview = useCallback(
    (book: Audiobook) => {
      setPreviewBookAsin(book.asin);
      recordViewed(book.asin);
    },
    [recordViewed]
  );

  const handleToggleQuickSave = useCallback((book: Audiobook) => {
    setCollections((prev) => {
      const personalIdx = prev.findIndex((c) => !c.isEditorial);
      if (personalIdx === -1) {
        return [
          ...prev,
          {
            id: `col-${Date.now()}`,
            name: 'My List',
            description: 'Personal saved audiobook shelf.',
            asins: [book.asin],
            createdAt: new Date().toISOString(),
            isEditorial: false,
          },
        ];
      }
      return prev.map((col, idx) => {
        if (idx !== personalIdx) return col;
        const exists = col.asins.includes(book.asin);
        return {
          ...col,
          asins: exists ? col.asins.filter((a) => a !== book.asin) : [book.asin, ...col.asins],
        };
      });
    });
  }, []);

  const handleToggleBookInCollection = useCallback((collectionId: string, asin: string) => {
    setCollections((prev) =>
      prev.map((col) => {
        if (col.id !== collectionId) return col;
        const exists = col.asins.includes(asin);
        return {
          ...col,
          asins: exists ? col.asins.filter((a) => a !== asin) : [asin, ...col.asins],
        };
      })
    );
  }, []);

  const handleCreateCollection = useCallback((name: string, description: string) => {
    const id = `col-${Date.now()}`;
    setCollections((prev) => [
      {
        id,
        name,
        description,
        asins: [],
        createdAt: new Date().toISOString(),
        isEditorial: false,
      },
      ...prev,
    ]);
    return id;
  }, []);

  const handleDeleteCollection = useCallback((collectionId: string) => {
    setCollections((prev) => prev.filter((c) => c.id !== collectionId));
  }, []);

  const handleRecordQuery = useCallback((label: string, query: string, genre?: string) => {
    setRecentQueries((prev) => {
      const next: RecentQuery = {
        id: `rq-${Date.now()}`,
        label,
        query,
        genre,
        timestamp: new Date().toISOString(),
      };
      const updated = [next, ...prev.filter((r) => r.label.toLowerCase() !== label.toLowerCase())].slice(0, 6);
      try {
        window.localStorage.setItem(STORAGE_RECENT_QUERIES_KEY, JSON.stringify(updated));
      } catch {
        // ignore
      }
      return updated;
    });
  }, []);

  const handleExplorePreset = useCallback(
    (preset: { query?: string; genre?: string; narrator?: string }) => {
      setExploreFilters({
        ...DEFAULT_EXPLORE_FILTERS,
        query: preset.query || '',
        genres: preset.genre ? [preset.genre] : [],
        narrator: preset.narrator || '',
      });
      setExploreHubState({
        tab: preset.narrator ? 'narrators' : 'browse',
        moodId: null,
        narratorName: preset.narrator || null,
        seriesName: null,
      });
      setDestination('explore');
    },
    []
  );

  const handleJumpToExplore = useCallback((target: ExploreJumpTarget) => {
    if (target.query || target.genre) {
      setExploreFilters({
        ...DEFAULT_EXPLORE_FILTERS,
        query: target.query || '',
        genres: target.genre ? [target.genre] : [],
        narrator: target.narratorName || '',
      });
    }
    setExploreHubState({
      tab: target.tab || 'browse',
      moodId: target.moodId || null,
      narratorName: target.narratorName || null,
      seriesName: target.seriesName || null,
    });
    setDestination('explore');
  }, []);

  const handleOpenGraph = useCallback(
    (book: Audiobook) => {
      setGraphFocusAsin(book.asin);
      handleSelectInspector(book);
      setDestination('relationships');
    },
    [handleSelectInspector]
  );

  const activeNavMeta = NAV_ITEMS.find((n) => n.id === destination) || NAV_ITEMS[0];
  const streamNav = NAV_ITEMS.filter((i) => i.section === 'stream');
  const studioNav = NAV_ITEMS.filter((i) => i.section === 'studio');

  function renderNavButton(item: (typeof NAV_ITEMS)[number]) {
    const active = destination === item.id;
    const Icon =
      item.id === 'discover'
        ? Compass
        : item.id === 'explore'
        ? Search
        : item.id === 'library'
        ? HardDrive
        : item.id === 'downloads'
        ? Download
        : item.id === 'collections'
        ? Layers
        : item.id === 'rankings'
        ? Trophy
        : item.id === 'relationships'
        ? GitFork
        : item.id === 'info'
        ? Info
        : item.id === 'app'
        ? Smartphone
        : Database;

    const badgeCount =
      item.id === 'library' && kestrelBooks.length > 0
        ? kestrelBooks.length
        : item.id === 'downloads'
        ? kestrelDownloads.filter((d) =>
            ['downloading', 'queued', 'importing', 'resolving'].includes(d.status)
          ).length
        : null;

    return (
      <motion.button
        key={item.id}
        type="button"
        whileTap={{ scale: 0.97 }}
        onClick={() => setDestination(item.id)}
        aria-current={active ? 'page' : undefined}
        aria-label={sidebarCollapsed ? item.label : undefined}
        title={sidebarCollapsed ? `${item.label} (${item.shortcut})` : undefined}
        className={`relative w-full flex items-center rounded-lg text-sm transition-colors whitespace-nowrap ${
          sidebarCollapsed ? 'justify-center px-0 py-2.5' : 'justify-between gap-2.5 px-3 py-2'
        } ${
          active ? 'text-white font-medium' : 'text-[#94A0B8] hover:text-[#EDF0F7] hover:bg-white/[0.04]'
        }`}
      >
        {active && (
          <motion.span
            layoutId="sidebar-active-pill"
            transition={SPRING_SNAPPY}
            className="absolute inset-0 rounded-lg bg-white/[0.1] border border-white/[0.08]"
            aria-hidden="true"
          />
        )}
        <span className="relative z-10 inline-flex items-center gap-2.5">
          <Icon className={`w-4 h-4 shrink-0 ${active ? 'text-[#E5A93C]' : 'text-[#6B768F]'}`} />
          {!sidebarCollapsed && <span>{item.label}</span>}
        </span>
        {!sidebarCollapsed && badgeCount !== null && badgeCount > 0 && (
          <span
            className={`relative z-10 px-1.5 py-0.5 rounded-full text-[10px] font-mono font-semibold ml-auto mr-1 ${
              item.id === 'downloads'
                ? 'bg-amber-500/20 text-amber-400 border border-amber-500/30 animate-pulse'
                : 'bg-emerald-500/20 text-emerald-400 border border-emerald-500/30'
            }`}
          >
            {badgeCount}
          </span>
        )}
        {!sidebarCollapsed && (!badgeCount || badgeCount === 0) && (
          <span className="relative z-10 font-mono text-[10px] text-[#5B667E]">{item.shortcut}</span>
        )}
      </motion.button>
    );
  }

  return (
    <MotionConfig reducedMotion="user">
    <div className="h-screen w-screen overflow-hidden bg-[#090C12] text-[#EDF0F7] flex">
      {/* Desktop Sidebar: Collapsible to compact icon rail; hidden on mobile/tablet (< lg) */}
      <aside
        aria-label="Primary workspace navigation"
        className={`hidden lg:flex shrink-0 h-full border-r border-white/[0.07] bg-[#0B0E17] flex-col justify-between overflow-hidden transition-[width] duration-200 ease-[var(--ease-out-expo)] ${
          sidebarCollapsed ? 'w-[68px]' : 'w-[224px]'
        }`}
      >
        <div className={sidebarCollapsed ? 'p-3 space-y-5' : 'p-4 space-y-6'}>
          <div
            className={`flex items-center ${
              sidebarCollapsed ? 'justify-center' : 'justify-between gap-2'
            }`}
          >
            {!sidebarCollapsed && (
              <button
                type="button"
                onClick={() => setDestination('discover')}
                className="text-left px-2.5 py-1.5 rounded-lg hover:bg-white/[0.03] transition-colors min-w-0"
              >
                <span className="font-editorial text-xl font-semibold tracking-tight text-white block whitespace-nowrap">
                  LibexDB
                </span>
              </button>
            )}

            <motion.button
              type="button"
              whileTap={{ scale: 0.94 }}
              onClick={() => setSidebarCollapsed((prev) => !prev)}
              aria-label={sidebarCollapsed ? 'Expand sidebar' : 'Collapse sidebar'}
              aria-expanded={!sidebarCollapsed}
              title={sidebarCollapsed ? 'Expand sidebar ([)' : 'Collapse sidebar ([)'}
              className="p-2 rounded-lg text-[#8E9BB3] hover:text-white hover:bg-white/[0.06] transition-colors shrink-0"
            >
              {sidebarCollapsed ? (
                <PanelLeftOpen className="w-4 h-4" />
              ) : (
                <PanelLeftClose className="w-4 h-4" />
              )}
            </motion.button>
          </div>

          <nav className={sidebarCollapsed ? 'space-y-4' : 'space-y-5'}>
            <div className="space-y-1">
              {!sidebarCollapsed && (
                <p className="px-3 text-[11px] font-medium text-[#6B768F] pb-1">Browse</p>
              )}
              {streamNav.map(renderNavButton)}
            </div>

            <div className="space-y-1 pt-4 border-t border-white/[0.06]">
              {!sidebarCollapsed && (
                <p className="px-3 text-[11px] font-medium text-[#6B768F] pb-1">Research Tools</p>
              )}
              {studioNav.map(renderNavButton)}
            </div>
          </nav>

          {/* Saved Shelves Quick Jump */}
          {!sidebarCollapsed && (
            <div className="pt-4 border-t border-white/[0.06] space-y-1.5">
              <p className="px-3 text-[11px] font-medium text-[#6B768F]">Saved Lists</p>
              <div className="space-y-0.5">
                {collections.slice(0, 4).map((col) => (
                  <button
                    key={col.id}
                    type="button"
                    onClick={() => setDestination('collections')}
                    className="w-full flex items-center justify-between gap-2 px-3 py-1.5 rounded-md text-xs text-[#8E9BB3] hover:text-white hover:bg-white/[0.04] transition-colors"
                  >
                    <span className="truncate">{col.name}</span>
                    <span className="font-mono tabular-nums text-[11px] text-[#5B667E]">
                      {col.asins.length}
                    </span>
                  </button>
                ))}
              </div>
            </div>
          )}
        </div>

        {/* Quiet Library Source Attribution */}
        {!sidebarCollapsed ? (
          <div className="p-4 border-t border-white/[0.06] text-[11px] text-[#6B768F] space-y-0.5">
            <p className="text-[#94A0B8] font-medium">Powered by LibexDB</p>
            <p className="font-mono tabular-nums text-[10px]">
              {stats ? `${(stats.books / 1_000_000).toFixed(2)}M audiobooks indexed` : 'Open audiobook metadata'}
            </p>
          </div>
        ) : (
          <div className="p-3 border-t border-white/[0.06] flex justify-center">
            <button
              type="button"
              onClick={() => setDestination('discover')}
              aria-label="LibexDB Home"
              title="LibexDB"
              className="font-editorial text-sm font-semibold text-[#94A0B8] hover:text-white transition-colors"
            >
              L
            </button>
          </div>
        )}
      </aside>

      {/* Main Column */}
      <div className="flex-1 min-w-0 h-full flex flex-col overflow-hidden">
        {/* Clean Responsive Top Bar */}
        <header className="h-14 shrink-0 border-b border-white/[0.07] bg-[#0B0E17]/90 backdrop-blur-md px-3.5 sm:px-6 flex items-center justify-between gap-2.5 sm:gap-6 lg:gap-8">
          {/* Mobile Brand + Desktop Breadcrumb */}
          <button
            type="button"
            onClick={() => setDestination('discover')}
            className="lg:hidden font-editorial text-lg font-semibold tracking-tight text-white whitespace-nowrap shrink-0"
          >
            LibexDB
          </button>

          <div className="hidden lg:flex items-center gap-2 text-xs whitespace-nowrap shrink-0">
            <span className="text-[#7D8AA3]">LibexDB</span>
            <span className="text-[#525E75]" aria-hidden="true">
              /
            </span>
            <span className="font-medium text-[#F3F5FA]">{activeNavMeta.label}</span>
          </div>

          <button
            type="button"
            onClick={() => setCommandOpen(true)}
            aria-label="Search stories, authors, narrators, worlds"
            className="flex-1 min-w-0 max-w-md flex items-center justify-between gap-2 px-3 sm:px-3.5 py-1.5 rounded-full bg-[#121725] border border-white/[0.09] hover:border-white/[0.18] text-xs text-[#8E9BB3] hover:text-[#CBD5E1] transition-colors"
          >
            <span className="inline-flex items-center gap-2 min-w-0 truncate">
              <Search className="w-3.5 h-3.5 text-[#7D8AA3] shrink-0" />
              <span className="truncate sm:hidden">Search stories...</span>
              <span className="truncate hidden sm:inline">
                Search stories, authors, narrators, worlds...
              </span>
            </span>
            <kbd className="hidden sm:inline-block font-mono text-[10px] text-[#7D8AA3] px-1.5 py-0.5 rounded bg-white/[0.05] shrink-0">
              Ctrl K
            </kbd>
          </button>

          <div className="flex items-center shrink-0">
            <button
              type="button"
              onClick={() => {
                if (selectedBook) {
                  setSelectedBookAsin(null);
                } else if (catalog[0]) {
                  handleSelectInspector(catalog[0]);
                }
              }}
              aria-pressed={Boolean(selectedBook)}
              aria-label={selectedBook ? 'Hide Research Inspector' : 'Open Research Inspector'}
              className={`inline-flex items-center gap-1.5 sm:gap-2 px-2.5 sm:px-3.5 py-1.5 rounded-lg text-xs font-medium transition-colors whitespace-nowrap shrink-0 ${
                selectedBook
                  ? 'bg-[#6366F1]/22 text-[#C7D2FE] border border-[#6366F1]/45'
                  : 'bg-white/[0.05] text-[#CBD5E1] border border-white/[0.09] hover:bg-white/[0.09] hover:text-white'
              }`}
            >
              <PanelRight className="w-3.5 h-3.5" />
              <span className="hidden sm:inline">
                {selectedBook ? 'Hide Inspector' : 'Research Inspector'}
              </span>
              <span className="sm:hidden">{selectedBook ? 'Hide' : 'Inspect'}</span>
            </button>
          </div>
        </header>

        {/* Active Destination + Optional Power-User Right Inspector */}
        <div className="flex-1 min-h-0 flex overflow-hidden relative">
          <main className="flex-1 min-w-0 h-full overflow-y-auto pb-20 lg:pb-0">
            {destination === 'discover' && (
              <DiscoverView
                catalog={catalog}
                newReleases={newReleases}
                savedAsins={savedAsins}
                recentAsins={recentAsins}
                onOpenPreview={handleOpenPreview}
                onToggleSave={handleToggleQuickSave}
                onNavigate={setDestination}
                onJumpToExplore={handleJumpToExplore}
              />
            )}

            {destination === 'explore' && (
              <ExploreView
                catalog={catalog}
                filters={exploreFilters}
                initialHubTab={exploreHubState.tab}
                initialMoodId={exploreHubState.moodId}
                initialNarratorName={exploreHubState.narratorName}
                initialSeriesName={exploreHubState.seriesName}
                selectedAsin={selectedBookAsin}
                savedAsins={savedAsins}
                onChangeFilters={setExploreFilters}
                onOpenPreview={handleOpenPreview}
                onSelectInspector={handleSelectInspector}
                onToggleSave={handleToggleQuickSave}
                onOpenGraph={handleOpenGraph}
                onMergeLiveBooks={mergeLiveBooks}
                onRecordQuery={handleRecordQuery}
              />
            )}

            {destination === 'library' && (
              <LibraryView
                books={kestrelBooks}
                onPlayBook={setActivePlayingBook}
                onRefreshLibrary={refreshKestrelData}
              />
            )}

            {destination === 'downloads' && (
              <DownloaderView
                downloads={kestrelDownloads}
                health={kestrelHealth}
                onRefreshDownloads={refreshKestrelData}
                initialSearchQuery={downloaderQuery}
                onClearInitialSearch={() => setDownloaderQuery('')}
              />
            )}

            {destination === 'collections' && (
              <CollectionsView
                catalog={catalog}
                collections={collections}
                selectedAsin={selectedBookAsin}
                onSelectBook={handleSelectInspector}
                onCreateCollection={handleCreateCollection}
                onDeleteCollection={handleDeleteCollection}
                onToggleBookInCollection={handleToggleBookInCollection}
                onOpenGraph={handleOpenGraph}
              />
            )}

            {destination === 'rankings' && (
              <RankingsView
                catalog={catalog}
                selectedAsin={selectedBookAsin}
                onSelectBook={handleSelectInspector}
                onExplorePreset={handleExplorePreset}
                onOpenGraph={handleOpenGraph}
              />
            )}

            {destination === 'relationships' && (
              <RelationshipsView
                catalog={catalog}
                focusAsin={graphFocusAsin}
                selectedAsin={selectedBookAsin}
                onChangeFocusAsin={setGraphFocusAsin}
                onSelectBook={handleSelectInspector}
                onMergeLiveBooks={mergeLiveBooks}
                onExplorePreset={handleExplorePreset}
              />
            )}

            {destination === 'catalogue' && (
              <CatalogueView
                catalog={catalog}
                selectedAsin={selectedBookAsin}
                onSelectBook={handleSelectInspector}
                onMergeLiveBooks={mergeLiveBooks}
              />
            )}

            {destination === 'info' && (
              <LibraryInfoView
                books={kestrelBooks}
                health={kestrelHealth}
                onOpenLibrary={() => setDestination('library')}
                onRefresh={refreshKestrelData}
              />
            )}

            {destination === 'app' && <GetAppView />}
          </main>

          <AnimatePresence>
            {selectedBook && (
              <BookInspector
                key="book-inspector"
                book={selectedBook}
                catalog={catalog}
                collections={collections}
                onClose={() => setSelectedBookAsin(null)}
                onSelectBook={handleSelectInspector}
                onExploreFilter={handleExplorePreset}
                onOpenGraph={handleOpenGraph}
                onToggleBookInCollection={handleToggleBookInCollection}
              />
            )}
          </AnimatePresence>
        </div>
      </div>

      {/* Netflix / Prime Style Title Preview Modal (for Friendly Discover & Explore Browsing) */}
      <TitlePreviewModal
        book={previewBook}
        catalog={catalog}
        saved={previewBook ? savedAsins.has(previewBook.asin) : false}
        inLibrary={Boolean(findMatchingKestrelBook(previewBook))}
        onClose={() => setPreviewBookAsin(null)}
        onSelectPreview={handleOpenPreview}
        onToggleSave={handleToggleQuickSave}
        onOpenFullInspector={handleSelectInspector}
        onOpenGraph={handleOpenGraph}
        onJumpToNarrator={(name) =>
          handleJumpToExplore({ tab: 'narrators', narratorName: name })
        }
        onJumpToSeries={(name) =>
          handleJumpToExplore({ tab: 'series', seriesName: name })
        }
        onJumpToGenre={(genre) =>
          handleJumpToExplore({ tab: 'browse', genre })
        }
        onStreamBook={(book) => {
          const local = findMatchingKestrelBook(book);
          if (local) {
            setActivePlayingBook(local);
          }
        }}
        onAcquireBook={(book) => {
          const cleanedTitle = book.title
            .replace(/\s*\([^)]*\)/g, '')
            .split(/[:–—]/)[0]
            .trim();
          const searchQ = cleanedTitle || book.title;
          setDownloaderQuery(searchQ);
          setPreviewBookAsin(null);
          setDestination('downloads');
        }}
      />

      {/* Docked Audio Streaming Player */}
      <PlayerBar
        book={activePlayingBook}
        onClose={() => setActivePlayingBook(null)}
      />

      {/* Mobile Bottom Navigation Bar (< lg) */}
      <nav
        aria-label="Mobile navigation"
        className="lg:hidden fixed inset-x-0 bottom-0 z-40 h-16 border-t border-white/[0.09] bg-[#0B0E17]/95 backdrop-blur-xl grid grid-cols-5 px-1"
      >
        {(
          [
            ['discover', 'Discover', Compass],
            ['library', 'Library', HardDrive],
            ['downloads', 'Downloads', Download],
            ['explore', 'Explore', Search],
          ] as const
        ).map(([id, label, Icon]) => {
          const active = destination === id && !mobileMenuOpen;
          return (
            <motion.button
              key={id}
              type="button"
              whileTap={{ scale: 0.9 }}
              onClick={() => {
                setDestination(id);
                setMobileMenuOpen(false);
              }}
              aria-current={active ? 'page' : undefined}
              className={`relative flex flex-col items-center justify-center gap-1 text-[11px] font-medium transition-colors ${
                active ? 'text-[#E5A93C]' : 'text-[#8E9BB3] hover:text-white'
              }`}
            >
              {active && (
                <motion.span
                  layoutId="mobile-tab-indicator"
                  transition={SPRING_SNAPPY}
                  className="absolute top-0 inset-x-4 h-0.5 rounded-full bg-[#E5A93C]"
                  aria-hidden="true"
                />
              )}
              <Icon className="w-5 h-5" />
              <span>{label}</span>
            </motion.button>
          );
        })}

        <motion.button
          type="button"
          whileTap={{ scale: 0.9 }}
          onClick={() => setMobileMenuOpen((prev) => !prev)}
          aria-expanded={mobileMenuOpen}
          aria-label="Open more research tools"
          className={`relative flex flex-col items-center justify-center gap-1 text-[11px] font-medium transition-colors ${
            mobileMenuOpen ||
            destination === 'rankings' ||
            destination === 'relationships' ||
            destination === 'catalogue'
              ? 'text-[#E5A93C]'
              : 'text-[#8E9BB3] hover:text-white'
          }`}
        >
          {(mobileMenuOpen ||
            destination === 'rankings' ||
            destination === 'relationships' ||
            destination === 'catalogue' ||
            destination === 'info') && (
            <motion.span
              layoutId="mobile-tab-indicator"
              transition={SPRING_SNAPPY}
              className="absolute top-0 inset-x-4 h-0.5 rounded-full bg-[#E5A93C]"
              aria-hidden="true"
            />
          )}
          <Menu className="w-5 h-5" />
          <span>Tools</span>
        </motion.button>
      </nav>

      {/* Mobile Tools & Saved Lists Sheet (< lg) */}
      <AnimatePresence>
        {mobileMenuOpen && (
          <motion.div
            key="mobile-tools-backdrop"
            initial={{ opacity: 0 }}
            animate={{ opacity: 1, transition: BACKDROP_ENTER }}
            exit={{ opacity: 0, transition: BACKDROP_EXIT }}
            className="lg:hidden fixed inset-0 z-50 flex flex-col justify-end bg-[#05070C]/75 backdrop-blur-sm"
            role="dialog"
            aria-modal="true"
            aria-label="Research tools and saved lists"
            onClick={() => setMobileMenuOpen(false)}
          >
            <motion.div
              key="mobile-tools-sheet"
              initial={{ y: 40, opacity: 0 }}
              animate={{ y: 0, opacity: 1, transition: SPRING_GENTLE }}
              exit={{ y: 20, opacity: 0, transition: SUBTLE_EXIT }}
              className="rounded-t-2xl border-t border-white/[0.12] bg-[#0E121E] px-5 pt-4 pb-8 space-y-5 shadow-2xl max-h-[80vh] overflow-y-auto"
              onClick={(e) => e.stopPropagation()}
            >
              <div className="flex items-center justify-between">
                <p className="font-editorial text-lg font-semibold text-white">Research Tools</p>
                <motion.button
                  type="button"
                  whileTap={{ scale: 0.9 }}
                  onClick={() => setMobileMenuOpen(false)}
                  aria-label="Close tools menu"
                  className="p-2 rounded-full bg-white/[0.06] text-[#CBD5E1] hover:text-white"
                >
                  <X className="w-4 h-4" />
                </motion.button>
              </div>

              <div className="grid grid-cols-1 gap-2">
                {studioNav.map((item) => {
                  const active = destination === item.id;
                  const Icon =
                    item.id === 'rankings'
                      ? Trophy
                      : item.id === 'relationships'
                      ? GitFork
                      : item.id === 'info'
                      ? Info
                      : item.id === 'app'
                      ? Smartphone
                      : Database;
                  const desc =
                    item.id === 'rankings'
                      ? 'Bayesian quality leaderboards & narrators'
                      : item.id === 'relationships'
                      ? 'Interactive author, series & narrator graph'
                      : item.id === 'info'
                      ? 'Library storage size, runtime & format breakdown by series'
                      : item.id === 'app'
                      ? 'Download BookPlayer Android APK directly from this server'
                      : 'Full searchable metadata table & CSV export';
                  return (
                    <motion.button
                      key={item.id}
                      type="button"
                      whileTap={{ scale: 0.97 }}
                      onClick={() => {
                        setDestination(item.id);
                        setMobileMenuOpen(false);
                      }}
                      className={`flex items-center gap-3.5 px-4 py-3 rounded-xl border text-left transition-colors ${
                        active
                          ? 'bg-[#6366F1]/18 border-[#6366F1]/45 text-white'
                          : 'bg-[#121725] border-white/[0.07] text-[#EDF0F7] hover:border-white/[0.18]'
                      }`}
                    >
                      <Icon
                        className={`w-5 h-5 shrink-0 ${
                          active ? 'text-[#E5A93C]' : 'text-[#818CF8]'
                        }`}
                      />
                      <div className="min-w-0">
                        <p className="text-sm font-medium">{item.label}</p>
                        <p className="text-xs text-[#8E9BB3] truncate">{desc}</p>
                      </div>
                    </motion.button>
                  );
                })}
              </div>

              <div className="pt-3 border-t border-white/[0.07] space-y-2">
                <p className="text-xs font-medium text-[#7D8AA3]">Saved Lists</p>
                <div className="grid grid-cols-2 gap-2">
                  {collections.slice(0, 4).map((col) => (
                    <motion.button
                      key={col.id}
                      type="button"
                      whileTap={{ scale: 0.96 }}
                      onClick={() => {
                        setDestination('collections');
                        setMobileMenuOpen(false);
                      }}
                      className="flex items-center justify-between gap-2 px-3 py-2.5 rounded-xl bg-[#121725] border border-white/[0.07] text-xs text-[#CBD5E1] text-left"
                    >
                      <span className="truncate">{col.name}</span>
                      <span className="font-mono text-[11px] text-[#7D8AA3] shrink-0">
                        {col.asins.length}
                      </span>
                    </motion.button>
                  ))}
                </div>
              </div>
            </motion.div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Global Command Search */}
      <CommandPalette
        open={commandOpen}
        catalog={catalog}
        onClose={() => setCommandOpen(false)}
        onSelectBook={(book) => {
          if (destination === 'discover' || destination === 'explore') {
            handleOpenPreview(book);
          } else {
            handleSelectInspector(book);
          }
        }}
        onNavigate={setDestination}
        onRunExploreQuery={(q) => handleJumpToExplore({ tab: 'browse', query: q })}
        onMergeLiveBooks={mergeLiveBooks}
      />
    </div>
    </MotionConfig>
  );
}
