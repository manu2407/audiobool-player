<script lang="ts">
  import { onMount } from "svelte";
  import { open } from "@tauri-apps/plugin-dialog";
  import Icon from "$lib/Icon.svelte";
  import { api } from "$lib/api";
  import { DSP_PROFILES, DSP_ORDER, type DspPreset } from "$lib/dsp";
  import { formatTime, resolveCoverSrc } from "$lib/format";
  import { DEFAULT_PLUGINS } from "$lib/discovery";
  import type {
    BookDetail,
    BookSummary,
    Bookmark,
    DiscoveryBook,
    DiscoveryPlugin,
    ThemeSelection,
    SleepMode,
    CustomCollection,
  } from "$lib/types";

  import Titlebar from "$lib/components/Titlebar.svelte";
  import Sidebar from "$lib/components/Sidebar.svelte";
  import PlayerBar from "$lib/components/PlayerBar.svelte";
  import ChaptersDrawer from "$lib/components/ChaptersDrawer.svelte";
  import CommandPalette from "$lib/components/CommandPalette.svelte";
  import ShortcutsModal from "$lib/components/ShortcutsModal.svelte";

  import LibraryView from "$lib/views/LibraryView.svelte";
  import BookDetailsView from "$lib/views/BookDetailsView.svelte";
  import NowPlayingView from "$lib/views/NowPlayingView.svelte";
  import StageView from "$lib/views/StageView.svelte";
  import CollectionsView from "$lib/views/CollectionsView.svelte";
  import HistoryView from "$lib/views/HistoryView.svelte";
  import DiscoverView from "$lib/views/DiscoverView.svelte";
  import SettingsView from "$lib/views/SettingsView.svelte";
  import ZenView from "$lib/views/ZenView.svelte";

  type NavView =
    | "library"
    | "details"
    | "player"
    | "stage"
    | "history"
    | "collections"
    | "settings"
    | "discover"
    | "zen";

  // ---- navigation & shell state -------------------------------------------
  let activeNav = $state<NavView>("library");
  let sidebarCollapsed = $state(false);
  let libraryFilter = $state<"all" | "progress" | "favorites" | "completed">("all");
  let libraryCollection = $state<{ id: string; name: string; bookIds: string[] } | null>(null);
  let chaptersDrawerOpen = $state(false);
  let commandPaletteOpen = $state(false);
  let shortcutsOpen = $state(false);

  // ---- settings ------------------------------------------------------------
  let themeSelection = $state<ThemeSelection>("midnight");
  let prefersLight = $state(false);
  const theme = $derived(
    themeSelection === "system" ? (prefersLight ? "paper" : "midnight") : themeSelection
  );

  const ACCENT_KEY = "accent_color";
  const DEFAULT_ACCENT = "#f2b33d";
  let accent = $state(DEFAULT_ACCENT);        // user-selected accent (shell)
  let bookAccent = $state(DEFAULT_ACCENT);    // per-book cover average (zen)
  let sleepFadeOut = $state(true);
  let plugins = $state<DiscoveryPlugin[]>(DEFAULT_PLUGINS.map((p) => ({ ...p })));

  $effect(() => {
    document.documentElement.setAttribute("data-theme", theme);
  });

  $effect(() => {
    const mq = window.matchMedia("(prefers-color-scheme: light)");
    const update = () => (prefersLight = mq.matches);
    update();
    mq.addEventListener("change", update);
    return () => mq.removeEventListener("change", update);
  });

  $effect(() => {
    // Data hue only: progress fills, EQ bars, focus marks. Chrome stays neutral.
    const root = document.documentElement;
    root.style.setProperty("--accent", accent);
    root.style.setProperty("--accent-2", accent);
    root.style.setProperty("--accent-deep", accent);
  });

  // ---- library --------------------------------------------------------------
  let books = $state<BookSummary[]>([]);
  let booksLoading = $state(true);
  let detail = $state<BookDetail | null>(null);
  let bookmarks = $state<Bookmark[]>([]);
  let folderPath = $state<string | null>(null);
  let scanning = $state(false);
  let opening = $state(false);
  let error = $state("");
  let toast = $state<string | null>(null);
  let toastTimer: number | null = null;
  let customCollections = $state<CustomCollection[]>([]);

  const currentBook = $derived(detail?.book ?? null);

  function flash(message: string) {
    toast = message;
    if (toastTimer) window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => { toast = null; }, 2300);
  }

  function fail(message: string, e: unknown) {
    console.error(message, e);
    error = `${message}${e instanceof Error ? `: ${e.message}` : ""}`;
  }

  async function refreshBooks() {
    try {
      books = await api.listBooks();
    } catch (e) {
      fail("Could not list books", e);
    } finally {
      booksLoading = false;
    }
  }

  async function pickFolder() {
    try {
      const selected = await open({ directory: true, multiple: false });
      if (typeof selected === "string") {
        folderPath = selected;
        await runScan();
      }
    } catch (e) {
      fail("Folder selection failed", e);
    }
  }

  async function runScan() {
    if (!folderPath || scanning) return;
    scanning = true;
    error = "";
    try {
      const s = await api.scanLibrary(folderPath);
      flash(`+${s.added_count} added · −${s.removed_count} removed${s.failure_count > 0 ? ` · ${s.failure_count} unreadable` : ""}`);
      await refreshBooks();
    } catch (e) {
      fail("Scan failed", e);
    } finally {
      scanning = false;
    }
  }

  // ---- playback -------------------------------------------------------------
  let playing = $state(false);
  let positionMs = $state(0);
  let durationMs = $state(0);
  let speed = $state(1.0);
  let volume = $state(1.0);
  let dspPreset = $state<DspPreset>("flat");
  let speedLoaded = $state(false);

  async function persistPosition() {
    if (!detail || !durationMs) return;
    try {
      await api.savePosition(detail.book.book_id, positionMs, durationMs);
    } catch {}
  }

  async function startPlayback(book: BookSummary, atMs: number) {
    try {
      await api.mpvPlay(book.file_path, atMs, speed);
      playing = true;
      // Reflect new book instantly rather than waiting for the next poll.
      positionMs = atMs;
      durationMs = book.duration_ms;
    } catch (e) {
      fail("Could not start playback", e);
    }
  }

  async function openBook(book: BookSummary) {
    if (opening) return;
    opening = true;
    error = "";
    try {
      await persistPosition();
      const d = await api.getBook(book.book_id);
      detail = d;
      bookmarks = await api.listBookmarks(book.book_id).catch(() => []);
      const resumeMs = d.resume?.saved_position_ms ?? d.resume?.resume_position_ms ?? 0;
      const startMs = resumeMs > 0 ? resumeMs : 0;
      positionMs = startMs;
      durationMs = book.duration_ms;
      const savedSpeed = d.resume?.playback_speed;
      if (savedSpeed && savedSpeed >= 0.5 && savedSpeed <= 3) {
        speed = savedSpeed;
      } else if (!speedLoaded) {
        speed = 1.0;
      }
      speedLoaded = true;
      activeNav = "details";
      void api.coverAccent(book.book_id).then((a) => { if (a) bookAccent = a; }).catch(() => {});
      await startPlayback(book, startMs);
    } catch (e) {
      fail("Could not open book", e);
    } finally {
      opening = false;
    }
  }

  async function togglePlay() {
    if (!detail) return;
    try {
      if (playing) {
        await api.mpvSetPaused(true);
        await persistPosition();
        playing = false;
      } else {
        await api.mpvSetPaused(false);
        playing = true;
      }
    } catch (e) {
      fail("Playback command failed", e);
    }
  }

  async function togglePlayBook(book: BookSummary) {
    if (detail?.book.book_id === book.book_id) {
      await togglePlay();
      return;
    }
    await openBook(book);
  }

  async function skip(seconds: number) {
    try {
      await api.mpvSeekRelative(seconds);
      positionMs = Math.max(0, Math.min(durationMs, positionMs + seconds * 1000));
    } catch (e) {
      fail("Seek failed", e);
    }
  }

  async function seekAbsolute(ms: number) {
    try {
      await api.mpvSeekAbsolute(ms / 1000);
      positionMs = ms;
    } catch (e) {
      fail("Seek failed", e);
    }
  }

  function stepChapter(dir: 1 | -1) {
    const chapters = detail?.chapters ?? [];
    if (chapters.length === 0) return;
    let idx = -1;
    chapters.forEach((c, i) => { if (positionMs >= c.start_ms) idx = i; });
    const next = Math.max(0, Math.min(chapters.length - 1, (idx === -1 ? 0 : idx) + dir));
    void seekAbsolute(chapters[next].start_ms);
  }

  async function setVolume(vol: number) {
    volume = Math.max(0, Math.min(1, vol));
    try {
      await api.mpvSetVolume(volume);
    } catch {}
  }

  function toggleMute() {
    void setVolume(volume > 0 ? 0 : 0.8);
  }

  const SPEEDS = [0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5];
  async function cycleSpeed() {
    const idx = SPEEDS.findIndex((s) => Math.abs(s - speed) < 0.01);
    speed = SPEEDS[(idx + 1) % SPEEDS.length];
    try {
      await api.mpvSetSpeed(speed);
      if (detail) await api.saveSpeed(detail.book.book_id, speed);
    } catch {}
  }

  async function cycleDsp() {
    const idx = DSP_ORDER.indexOf(dspPreset);
    dspPreset = DSP_ORDER[(idx + 1) % DSP_ORDER.length];
    try {
      await api.mpvSetAudioFilter(DSP_PROFILES[dspPreset].filter);
      await api.setSetting("dsp_preset", dspPreset);
    } catch {}
  }

  // ---- sleep timer -----------------------------------------------------------
  let sleep = $state<SleepMode>({ kind: "off" });
  let sleepLeftMs = $state(0);
  let preFadeVolume = $state<number | null>(null);

  function armSleepMinutes(minutes: number) {
    sleep = { kind: "minutes", endsAt: Date.now() + minutes * 60_000, label: `${minutes}m` };
    sleepLeftMs = minutes * 60_000;
    flash(`Sleep in ${minutes} min`);
  }

  function armSleepChapter() {
    const chapters = detail?.chapters ?? [];
    const pos = positionMs;
    for (const ch of chapters) {
      if (pos < ch.end_ms) {
        sleep = { kind: "chapter", armedEndMs: ch.end_ms };
        sleepLeftMs = 0;
        flash("Stops at end of chapter");
        return;
      }
    }
    flash("Already at the last chapter — sleep not armed");
  }

  function clearSleep() {
    sleep = { kind: "off" };
    sleepLeftMs = 0;
    if (preFadeVolume !== null) {
      void setVolume(preFadeVolume);
      preFadeVolume = null;
    }
  }

  function cycleSleep() {
    const order = [15, 30, 45, 60];
    if (sleep.kind === "off") return armSleepMinutes(15);
    if (sleep.kind === "chapter") return clearSleep();
    const current = Math.round(sleepLeftMs / 60000);
    const idx = order.findIndex((m) => m >= current);
    if (idx === 3) clearSleep();
    else armSleepMinutes(order[idx + 1] ?? 15);
  }

  async function fireSleepTimer(message: string) {
    try {
      await api.mpvSetPaused(true);
      playing = false;
      await persistPosition();
    } catch {}
    sleep = { kind: "off" };
    sleepLeftMs = 0;
    flash(message);
  }

  async function checkSleepTimer() {
    if (sleep.kind === "minutes") {
      sleepLeftMs = Math.max(0, sleep.endsAt - Date.now());
      if (sleepFadeOut && sleepLeftMs <= 60_000 && sleepLeftMs > 0 && playing) {
        if (preFadeVolume === null) preFadeVolume = volume;
        const factor = Math.max(0.01, sleepLeftMs / 60_000);
        const target = Math.max(0.01, Math.round(preFadeVolume * factor * 100) / 100);
        await setVolume(target);
      }
      if (sleepLeftMs <= 0) {
        const orig = preFadeVolume;
        preFadeVolume = null;
        await fireSleepTimer(sleepFadeOut ? "Sleep timer ended — faded gently." : "Sleep timer ended — position saved.");
        if (orig !== null) await setVolume(orig);
      }
    } else if (sleep.kind === "chapter" && positionMs >= sleep.armedEndMs) {
      await fireSleepTimer("End of chapter — position saved.");
    }
  }

  // ---- favorites & bookmarks ---------------------------------------------------
  async function toggleFavorite(book: BookSummary) {
    const next = !book.is_favorite;
    books = books.map((b) => (b.book_id === book.book_id ? { ...b, is_favorite: next } : b));
    if (detail?.book.book_id === book.book_id) detail.book.is_favorite = next;
    try {
      await api.setFavorite(book.book_id, next);
    } catch (e) {
      console.warn("Failed to persist favorite", e);
    }
  }

  async function addBookmark(note = "") {
    if (!detail) return;
    try {
      await api.addBookmark(detail.book.book_id, positionMs, note || null);
      bookmarks = await api.listBookmarks(detail.book.book_id);
      flash(`Marked at ${formatTime(positionMs)}`);
    } catch (e) {
      fail("Bookmark failed", e);
    }
  }

  async function removeBookmark(id: number) {
    if (!detail) return;
    try {
      await api.deleteBookmark(id);
      bookmarks = await api.listBookmarks(detail.book.book_id);
    } catch (e) {
      fail("Delete bookmark failed", e);
    }
  }

  async function jumpBookmark(bm: Bookmark) {
    await seekAbsolute(bm.position_ms);
    chaptersDrawerOpen = false;
  }

  // ---- collections -------------------------------------------------------------
  async function persistCollections(list: CustomCollection[]) {
    customCollections = list;
    try {
      await api.setSetting("custom_collections", JSON.stringify(list));
    } catch {}
  }

  function createCollection(name: string, bookIds: string[]) {
    const col: CustomCollection = { id: `col-${Date.now()}`, name, bookIds };
    void persistCollections([...customCollections, col]);
    flash(`“${name}” created`);
  }

  function deleteCollection(id: string) {
    const col = customCollections.find((c) => c.id === id);
    void persistCollections(customCollections.filter((c) => c.id !== id));
    if (libraryCollection?.id === id) libraryCollection = null;
    if (col) flash(`“${col.name}” deleted`);
  }

  function openCollection(col: CustomCollection) {
    libraryCollection = { id: col.id, name: col.name, bookIds: col.bookIds };
    libraryFilter = "all";
    activeNav = "library";
  }

  function openShelf(filter: "all" | "progress" | "favorites" | "completed" | "recent") {
    libraryCollection = null;
    libraryFilter = filter === "recent" ? "all" : filter;
    activeNav = "library";
  }

  // ---- discovery ---------------------------------------------------------------
  async function playRemoteBook(book: DiscoveryBook) {
    if (opening) return;
    opening = true;
    error = "";
    try {
      await persistPosition();
      const streamUrl = book.stream_url || (await import("$lib/discovery").then((m) => m.resolveStreamUrl(book.remote_id)));
      if (!streamUrl) throw new Error("Could not find a direct stream for this item.");
      const remote: BookSummary = {
        book_id: `remote-${book.source_id}-${book.remote_id}`,
        file_path: streamUrl,
        fingerprint: book.remote_id,
        title: book.title,
        author: book.author,
        album: book.source_id === "librivox" ? "LibriVox" : "Internet Archive",
        narrator: book.author,
        series: null,
        publisher: book.source_id.toUpperCase(),
        genre: null,
        year: null,
        description: book.description ?? null,
        duration_ms: 0,
        format: "stream",
        bitrate_kbps: null,
        sample_rate_hz: null,
        cover_art_path: book.cover_url ?? null,
        file_size: 0,
        modified_at: Date.now(),
        added_at: Date.now(),
        last_played_at: Date.now(),
        resume_position_ms: 0,
        is_favorite: false,
      };
      detail = { book: remote, chapters: [], resume: { resume_position_ms: 0, saved_position_ms: 0, playback_speed: 1.0 } };
      bookmarks = [];
      durationMs = 0;
      positionMs = 0;
      activeNav = "player";
      await startPlayback(remote, 0);
    } catch (e) {
      fail("Could not stream that book", e);
    } finally {
      opening = false;
    }
  }

  async function togglePlugin(id: string) {
    plugins = plugins.map((p) => (p.id === id ? { ...p, enabled: !p.enabled } : p));
    try {
      await api.setSetting("enabled_plugins", JSON.stringify(plugins.filter((p) => p.enabled).map((p) => p.id)));
    } catch {}
  }

  // ---- settings -----------------------------------------------------------------
  async function selectTheme(t: ThemeSelection) {
    themeSelection = t;
    try {
      await api.setSetting("theme_preset", t);
    } catch {}
  }

  function selectAccent(a: string) {
    accent = a;
    void api.setSetting(ACCENT_KEY, a).catch(() => {});
  }

  async function toggleSleepFade() {
    sleepFadeOut = !sleepFadeOut;
    try {
      await api.setSetting("sleep_fade_out", String(sleepFadeOut));
    } catch {}
  }

  function exportBackup() {
    const payload = {
      version: 1,
      exported_at: Date.now(),
      theme: themeSelection,
      books: books.map((b) => ({ book_id: b.book_id, file_path: b.file_path, title: b.title, resume_position_ms: b.resume_position_ms, is_favorite: b.is_favorite, last_played_at: b.last_played_at })),
      bookmarks,
      collections: customCollections,
    };
    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: "application/json" });
    const url = URL.createObjectURL(blob);
    const a = document.createElement("a");
    a.href = url;
    a.download = `audiobooks-backup-${new Date().toISOString().slice(0, 10)}.json`;
    a.click();
    URL.revokeObjectURL(url);
    flash("Backup exported.");
  }

  /** Best-effort restore: favorites/positions re-applied for books already in the
   *  library; bookmarks re-added when the book matches. Returns a summary. */
  async function restoreBackup(file: File): Promise<string> {
    const text = await file.text();
    let data: any;
    try {
      data = JSON.parse(text);
    } catch {
      throw new Error("That file is not valid JSON.");
    }
    const backupBooks: Array<Partial<BookSummary> & { book_id?: string; file_path?: string }> = Array.isArray(data?.books) ? data.books : [];
    const backupBookmarks: Array<Partial<Bookmark>> = Array.isArray(data?.bookmarks) ? data.bookmarks : [];
    const byId = new Map(books.map((b) => [b.book_id, b]));
    const byPath = new Map(books.map((b) => [b.file_path, b]));
    let favorites = 0, positions = 0, restored = 0;
    for (const bb of backupBooks) {
      const target = (bb.book_id && byId.get(bb.book_id)) || (bb.file_path && byPath.get(bb.file_path));
      if (!target) continue;
      if (typeof bb.is_favorite === "boolean" && bb.is_favorite !== target.is_favorite) {
        await api.setFavorite(target.book_id, bb.is_favorite).catch(() => {});
        favorites++;
      }
      if (typeof bb.resume_position_ms === "number" && bb.resume_position_ms > 0) {
        await api.savePosition(target.book_id, bb.resume_position_ms, target.duration_ms).catch(() => {});
        positions++;
      }
    }
    const matchedIds = new Set([...backupBooks.map((bb) => bb.book_id).filter(Boolean), ...backupBooks.map((bb) => (bb.file_path ? byPath.get(bb.file_path)?.book_id : undefined)).filter(Boolean)]);
    for (const bm of backupBookmarks) {
      const targetId = bm.book_id && matchedIds.has(bm.book_id) ? bm.book_id
        : backupBooks.find((bb) => byId.get(bb.book_id!) || (bb.file_path && byPath.get(bb.file_path)))?.book_id;
      const validId = targetId && byId.has(targetId) ? targetId : (bm.book_id && byId.has(bm.book_id) ? bm.book_id : null);
      if (!validId || typeof bm.position_ms !== "number") continue;
      const exists = bookmarks.some((b) => b.book_id === validId && Math.abs(b.position_ms - (bm.position_ms as number)) < 2000);
      if (exists) continue;
      await api.addBookmark(validId, bm.position_ms, bm.note ?? null).catch(() => {});
      restored++;
    }
    // Collections from backup, if any.
    if (Array.isArray(data?.collections)) {
      const merged = [...customCollections];
      for (const col of data.collections) {
        if (col && typeof col.name === "string" && Array.isArray(col.bookIds)) {
          merged.push({ id: `col-${Date.now()}-${merged.length}`, name: col.name, bookIds: col.bookIds.filter((id: string) => byId.has(id)) });
        }
      }
      await persistCollections(merged);
    }
    await refreshBooks();
    return `Restored ${positions} position${positions === 1 ? "" : "s"}, ${favorites} favorite${favorites === 1 ? "" : "s"}, ${restored} bookmark${restored === 1 ? "" : "s"}. New books need a rescan.`;
  }

  // ---- startup ------------------------------------------------------------------
  onMount(() => {
    let ticks = 0;
    const timer = window.setInterval(async () => {
      await pollStatus();
      await checkSleepTimer();
      ticks += 1;
      if (playing && ticks % 10 === 0) await persistPosition();
    }, 500);

    void (async () => {
      try {
        const savedTheme = await api.getSetting("theme_preset");
        const CHOICES = ["midnight", "sepia", "obsidian", "nord", "paper", "system"];
        if (savedTheme && CHOICES.includes(savedTheme)) themeSelection = savedTheme as ThemeSelection;

        const savedAccent = await api.getSetting(ACCENT_KEY);
        if (savedAccent && /^#[0-9a-fA-F]{3,8}$/.test(savedAccent)) accent = savedAccent;

        const savedDsp = await api.getSetting("dsp_preset");
        if (savedDsp && savedDsp in DSP_PROFILES) {
          dspPreset = savedDsp as DspPreset;
          await api.mpvSetAudioFilter(DSP_PROFILES[dspPreset].filter);
        }

        const savedFade = await api.getSetting("sleep_fade_out");
        if (savedFade !== null) sleepFadeOut = savedFade === "true";

        const savedRail = await api.getSetting("sidebar_collapsed");
        if (savedRail !== null) sidebarCollapsed = savedRail === "true";

        const savedPlugins = await api.getSetting("enabled_plugins");
        if (savedPlugins) {
          try {
            const ids = JSON.parse(savedPlugins) as string[];
            plugins = plugins.map((p) => ({ ...p, enabled: ids.includes(p.id) }));
          } catch {}
        }

        const savedCollections = await api.getSetting("custom_collections");
        if (savedCollections) {
          try {
            const parsed = JSON.parse(savedCollections) as CustomCollection[];
            if (Array.isArray(parsed)) customCollections = parsed.filter((c) => c && typeof c.name === "string" && Array.isArray(c.bookIds));
          } catch {}
        }

        const folder = await api.libraryFolder();
        if (folder?.path) folderPath = folder.path;
        await refreshBooks();
      } catch (e) {
        console.warn("Startup restore failed", e);
        booksLoading = false;
      }
    })();

    return () => {
      window.clearInterval(timer);
      void persistPosition();
    };
  });

  async function pollStatus() {
    try {
      const s = await api.mpvStatus();
      if (s.alive) {
        playing = s.playing;
        positionMs = s.position_ms;
        if (s.duration_ms > 0) durationMs = s.duration_ms;
        if (s.speed > 0) speed = s.speed;
      }
    } catch {}
  }

  function toggleSidebar() {
    sidebarCollapsed = !sidebarCollapsed;
    void api.setSetting("sidebar_collapsed", String(sidebarCollapsed)).catch(() => {});
  }

  function enterZen() {
    if (currentBook) activeNav = "zen";
  }
  function exitZen() {
    activeNav = "player";
  }

  // ---- keyboard ----------------------------------------------------------------
  function onKeydown(event: KeyboardEvent) {
    const target = event.target as HTMLElement;
    if (target.tagName === "INPUT" || target.tagName === "TEXTAREA" || target.tagName === "SELECT") return;

    if (activeNav === "zen") {
      // Zen owns its own transport keys; shell keeps only escape & zen exit.
      if (event.key === "z" || event.key === "Z") { event.preventDefault(); exitZen(); }
      return;
    }

    const meta = event.ctrlKey || event.metaKey;

    if (meta && event.key.toLowerCase() === "k") { event.preventDefault(); commandPaletteOpen = !commandPaletteOpen; return; }
    if (meta && event.key.toLowerCase() === "b") { event.preventDefault(); toggleSidebar(); return; }
    if (meta && event.key === "ArrowRight") { event.preventDefault(); stepChapter(1); return; }
    if (meta && event.key === "ArrowLeft") { event.preventDefault(); stepChapter(-1); return; }

    if (commandPaletteOpen || shortcutsOpen) {
      if (event.key === "Escape") { event.preventDefault(); commandPaletteOpen = false; shortcutsOpen = false; }
      return;
    }

    if (event.code === "Space") { event.preventDefault(); void togglePlay(); }
    else if (event.key === "ArrowLeft") { event.preventDefault(); void skip(-15); }
    else if (event.key === "ArrowRight") { event.preventDefault(); void skip(30); }
    else if (event.key === "ArrowUp") { event.preventDefault(); void setVolume(volume + 0.05); }
    else if (event.key === "ArrowDown") { event.preventDefault(); void setVolume(volume - 0.05); }
    else if (event.key === "m" || event.key === "M") { event.preventDefault(); toggleMute(); }
    else if (event.key === "b" || event.key === "B") { event.preventDefault(); void addBookmark(); }
    else if (event.key === "f" || event.key === "F") { if (currentBook) { event.preventDefault(); void toggleFavorite(currentBook); } }
    else if (event.key === "s" || event.key === "S") { event.preventDefault(); cycleSleep(); }
    else if (event.key === "d" || event.key === "D") { event.preventDefault(); void cycleDsp(); }
    else if (event.key === "z" || event.key === "Z") { event.preventDefault(); enterZen(); }
    else if (event.key === "?" || (event.shiftKey && event.key === "/")) { event.preventDefault(); shortcutsOpen = !shortcutsOpen; }
    else if (event.key === "1") { libraryCollection = null; libraryFilter = "all"; activeNav = "library"; }
    else if (event.key === "2") { activeNav = "discover"; }
    else if (event.key === "3") { if (currentBook) activeNav = "player"; }
    else if (event.key === "4") { enterZen(); }
    else if (event.key === "Escape") {
      if (chaptersDrawerOpen) chaptersDrawerOpen = false;
      else if (activeNav === "details") activeNav = "library";
      else if (activeNav === "settings") activeNav = "library";
    }
  }

  const contextTitle = $derived(
    activeNav === "details" && detail ? `${detail.book.title} — ${detail.book.author ?? "Unknown"}`
    : activeNav === "settings" ? "Settings"
    : null
  );
</script>

<svelte:window onkeydown={onKeydown} />

{#if activeNav === "zen" && currentBook}
  <ZenView
    book={currentBook}
    {detail}
    {playing}
    {positionMs}
    {durationMs}
    {speed}
    {volume}
    {dspPreset}
    {sleep}
    {sleepLeftMs}
    accent={bookAccent}
    bookmarks={bookmarks}
    onTogglePlay={togglePlay}
    onSeekRelative={skip}
    onSeekAbsolute={seekAbsolute}
    onStepChapter={stepChapter}
    onCycleSpeed={cycleSpeed}
    onSetVolume={setVolume}
    onToggleFavorite={toggleFavorite}
    onAddBookmark={addBookmark}
    onArmSleepMinutes={armSleepMinutes}
    onArmSleepChapter={armSleepChapter}
    onClearSleep={clearSleep}
    onSetDspPreset={(p: DspPreset) => { dspPreset = p; void api.mpvSetAudioFilter(DSP_PROFILES[p].filter); void api.setSetting("dsp_preset", p); }}
    onExit={exitZen}
  />
{:else}
  <div class="app-shell" class:rail-mode={sidebarCollapsed}>
    <Titlebar {contextTitle} />

    <div class="app-body">
      <Sidebar
        collapsed={sidebarCollapsed}
        {activeNav}
        playing={playing && !!currentBook}
        {folderPath}
        {scanning}
        {books}
        onNav={(v) => (activeNav = v as NavView)}
        onShelf={(f) => openShelf(f)}
        onToggleCollapse={toggleSidebar}
        onRescan={() => (folderPath ? void runScan() : void pickFolder())}
        onOpenZen={enterZen}
        onOpenSettings={() => (activeNav = "settings")}
        onOpenShortcuts={() => (shortcutsOpen = true)}
      />

      <main class="content" class:no-scroll={activeNav === "player" || activeNav === "stage"}>
        {#if error}
          <div class="error-banner" role="alert">
            <Icon name="bell" size={14} />
            <span>{error}</span>
            <button class="icon-btn" onclick={() => (error = "")} aria-label="Dismiss"><Icon name="close" size={14} /></button>
          </div>
        {/if}

        {#if activeNav === "library"}
          <LibraryView {books} filter={libraryFilter} collection={libraryCollection} {scanning} onFilterChange={(f) => (libraryFilter = f)} onOpenBook={openBook} onToggleFavorite={toggleFavorite} onPickFolder={pickFolder} />
        {:else if activeNav === "details"}
          <BookDetailsView
            {detail}
            loading={opening}
            {bookmarks}
            {playing}
            isCurrent={true}
            onBack={() => (activeNav = "library")}
            onTogglePlay={togglePlayBook}
            onToggleFavorite={toggleFavorite}
            onSeekAbsolute={seekAbsolute}
            onAddBookmark={() => addBookmark()}
            onDeleteBookmark={removeBookmark}
          />
        {:else if activeNav === "player"}
          {#if currentBook}
            <NowPlayingView
              book={currentBook}
              {detail}
              {playing}
              {positionMs}
              {durationMs}
              {speed}
              {volume}
              {dspPreset}
              {sleep}
              {sleepLeftMs}
              onTogglePlay={togglePlay}
              onSeekRelative={skip}
              onSeekAbsolute={seekAbsolute}
              onStepChapter={stepChapter}
              onCycleSpeed={cycleSpeed}
              onSetVolume={setVolume}
              onCycleDsp={cycleDsp}
              onCycleSleep={cycleSleep}
              onToggleFavorite={toggleFavorite}
              onAddBookmark={() => addBookmark()}
              onOpenZen={enterZen}
            />
            <button class="stage-fab" onclick={() => (activeNav = "stage")} title="Vinyl stage" aria-label="Open vinyl stage">
              <Icon name="disc" size={17} />
            </button>
          {:else}
            <div class="blank">
              <Icon name="disc" size={40} />
              <h2 class="display">Nothing playing</h2>
              <p>Pick something from your library and press play.</p>
              <button class="btn-primary" onclick={() => (activeNav = "library")}><Icon name="book-open" size={15} /> Browse library</button>
            </div>
          {/if}
        {:else if activeNav === "stage" && currentBook}
          <StageView book={currentBook} {playing} {positionMs} {durationMs} onTogglePlay={togglePlay} onClose={() => (activeNav = "player")} />
        {:else if activeNav === "history"}
          <HistoryView {books} onOpenBook={openBook} onToggleFavorite={toggleFavorite} />
        {:else if activeNav === "collections"}
          <CollectionsView
            {books}
            {customCollections}
            onOpenShelf={openShelf}
            onOpenCollection={openCollection}
            onCreateCollection={createCollection}
            onDeleteCollection={deleteCollection}
          />
        {:else if activeNav === "discover"}
          <DiscoverView {plugins} playingId={null} onTogglePlugin={togglePlugin} onPlayRemoteBook={playRemoteBook} />
        {:else if activeNav === "settings"}
          <SettingsView
            themeSelection={themeSelection}
            onSelectTheme={selectTheme}
            {accent}
            onSelectAccent={selectAccent}
            {sleepFadeOut}
            onToggleSleepFade={toggleSleepFade}
            {folderPath}
            {scanning}
            onRescan={() => (folderPath ? void runScan() : void pickFolder())}
            onExportBackup={exportBackup}
            onRestoreBackup={restoreBackup}
            onOpenShortcuts={() => (shortcutsOpen = true)}
          />
        {/if}
      </main>

      <PlayerBar
        book={currentBook}
        {detail}
        {playing}
        {positionMs}
        {durationMs}
        {speed}
        {volume}
        {dspPreset}
        {sleep}
        {sleepLeftMs}
        onTogglePlay={togglePlay}
        onSeekRelative={skip}
        onSeekAbsolute={seekAbsolute}
        onStepChapter={stepChapter}
        onCycleSpeed={cycleSpeed}
        onSetVolume={setVolume}
        onToggleFavorite={toggleFavorite}
        onAddBookmark={() => addBookmark()}
        onCycleDsp={cycleDsp}
        onArmSleepMinutes={armSleepMinutes}
        onArmSleepChapter={armSleepChapter}
        onClearSleep={clearSleep}
        onToggleChaptersDrawer={() => (chaptersDrawerOpen = !chaptersDrawerOpen)}
        onOpenZen={enterZen}
        onOpenPlayer={() => (activeNav = "player")}
      />
    </div>

    <ChaptersDrawer
      open={chaptersDrawerOpen}
      bookTitle={detail?.book.title ?? ""}
      chapters={detail?.chapters ?? []}
      {bookmarks}
      {positionMs}
      {playing}
      onClose={() => (chaptersDrawerOpen = false)}
      onJumpChapter={(ch) => { void seekAbsolute(ch.start_ms); chaptersDrawerOpen = false; }}
      onJumpBookmark={jumpBookmark}
      onAddBookmark={() => addBookmark()}
      onDeleteBookmark={removeBookmark}
    />
    <CommandPalette
      open={commandPaletteOpen}
      {books}
      currentBook={currentBook}
      {playing}
      onClose={() => (commandPaletteOpen = false)}
      onNavigate={(v) => { if (v === "library") { libraryCollection = null; libraryFilter = "all"; } activeNav = v as NavView; }}
      onOpenBook={openBook}
      onTogglePlay={togglePlay}
      onNextChapter={() => stepChapter(1)}
      onSeekRelative={skip}
      onCycleSpeed={cycleSpeed}
      onToggleFavorite={() => currentBook && toggleFavorite(currentBook)}
      onAddBookmark={() => addBookmark()}
      onOpenZen={enterZen}
    />
    <ShortcutsModal open={shortcutsOpen} onClose={() => (shortcutsOpen = false)} />
    {#if toast}<div class="toast" role="status">{toast}</div>{/if}
  </div>
{/if}

<style>
  .app-shell {
    height: 100vh;
    height: 100dvh;
    display: flex;
    flex-direction: column;
    background: var(--void);
    color: var(--text);
    overflow: hidden;
  }

  .app-body {
    flex: 1;
    display: flex;
    min-height: 0;
    position: relative;
  }

  .content {
    flex: 1;
    min-width: 0;
    min-height: 0;
    position: relative;
    overflow-y: auto;
    background: var(--void);
    padding-bottom: calc(var(--player-h) + 12px);
  }
  .content.no-scroll { overflow: hidden; padding-bottom: 0; }

  .error-banner {
    position: absolute;
    top: 10px; left: 50%; transform: translateX(-50%);
    z-index: 30;
    display: flex; align-items: center; gap: 10px;
    padding: 8px 12px;
    border-radius: var(--r-pill);
    background: rgba(229, 72, 77, 0.12);
    border: 1px solid rgba(229, 72, 77, 0.4);
    color: #ff8f8f; font-size: 12px;
  }

  .stage-fab {
    position: absolute;
    right: 18px; bottom: calc(var(--player-h) + 22px);
    z-index: 30;
    width: 42px; height: 42px;
    display: grid; place-items: center;
    border-radius: var(--r-pill);
    background: var(--panel-solid);
    border: 1px solid var(--line-2);
    color: var(--accent-2);
    box-shadow: var(--shadow-1);
    transition: transform 0.15s ease;
  }
  .stage-fab:hover { transform: scale(1.1); }

  .blank {
    height: 100%;
    display: flex; flex-direction: column;
    align-items: center; justify-content: center;
    gap: 12px; color: var(--text-3); text-align: center;
  }
  .blank h2 { font-size: 24px; color: var(--text); }
  .blank p { font-size: 12.5px; }
</style>
