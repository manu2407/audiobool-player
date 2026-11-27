<script lang="ts">
  import Icon, { type IconName } from "../Icon.svelte";
  import type { BookSummary } from "../types";

  let {
    collapsed = false,
    activeNav = "library",
    playing = false,
    folderPath = null,
    scanning = false,
    books = [],
    onNav,
    onShelf,
    onToggleCollapse,
    onRescan,
    onOpenZen,
    onOpenSettings,
    onOpenShortcuts,
  }: {
    collapsed?: boolean;
    activeNav?: string;
    playing?: boolean;
    folderPath?: string | null;
    scanning?: boolean;
    books?: BookSummary[];
    onNav: (view: string) => void;
    onShelf: (filter: "progress" | "favorites" | "completed") => void;
    onToggleCollapse: () => void;
    onRescan: () => void;
    onOpenZen: () => void;
    onOpenSettings: () => void;
    onOpenShortcuts: () => void;
  } = $props();

  const inProgress = $derived(books.filter((b) => (b.resume_position_ms ?? 0) > 30_000 && (b.resume_position_ms ?? 0) < (b.duration_ms ?? 0) - 60_000).length);
  const favorites = $derived(books.filter((b) => b.is_favorite).length);
  const completed = $derived(books.filter((b) => b.duration_ms > 0 && (b.resume_position_ms ?? 0) >= b.duration_ms - 60_000).length);

  const nav: Array<{ id: string; label: string; icon: IconName }> = [
    { id: "library", label: "Library", icon: "book-open" },
    { id: "discover", label: "Discover", icon: "explore" },
    { id: "history", label: "History", icon: "history" },
    { id: "collections", label: "Collections", icon: "star" },
  ];
</script>

<aside class="sidebar" class:rail={collapsed} aria-label="Primary navigation">
  <button class="brand" onclick={() => onNav("library")} title="Audiobooks — Library">
    <span class="brand-mark" aria-hidden="true"><span></span><span></span><span></span><span></span><span></span></span>
    {#if !collapsed}
      <span class="brand-text">
        <strong>Audiobooks</strong>
        <small>Stories stay with us.</small>
      </span>
    {/if}
  </button>

  <nav class="nav" aria-label="Sections">
    {#each nav as item (item.id)}
      <button
        class="nav-item"
        class:active={activeNav === item.id}
        onclick={() => onNav(item.id)}
        title={collapsed ? item.label : undefined}
        aria-current={activeNav === item.id ? "page" : undefined}
      >
        <Icon name={item.icon} size={19} />
        {#if !collapsed}<span>{item.label}</span>{/if}
      </button>
    {/each}

    <button
      class="nav-item now-playing"
      class:active={activeNav === "player"}
      onclick={() => onNav("player")}
      title={collapsed ? "Now Playing" : undefined}
      aria-current={activeNav === "player" ? "page" : undefined}
    >
      {#if playing}
        <span class="eq" aria-hidden="true"><span></span><span></span><span></span></span>
      {:else}
        <Icon name="disc" size={19} />
      {/if}
      {#if !collapsed}<span>Now Playing</span>{/if}
    </button>
  </nav>

  {#if !collapsed}
    <div class="shelf-label overline">Shelf</div>
    <div class="shelves">
      <button class="shelf" onclick={() => onShelf("progress")}>
        <Icon name="book-open" size={16} /><span>Currently Reading</span><em>{inProgress}</em>
      </button>
      <button class="shelf" onclick={() => onShelf("favorites")}>
        <Icon name="heart" size={16} /><span>Favorites</span><em>{favorites}</em>
      </button>
      <button class="shelf" onclick={() => onShelf("completed")}>
        <Icon name="check" size={16} /><span>Completed</span><em>{completed}</em>
      </button>
    </div>
  {/if}

  <div class="spacer"></div>

  {#if !collapsed}
    <div class="folder-card" title={folderPath ?? "No library folder linked"}>
      <div class="folder-path">
        <Icon name="folder" size={15} />
        <span>{folderPath ? folderPath.split("/").filter(Boolean).slice(-2).join("/") : "No folder linked"}</span>
      </div>
      <button class="rescan" onclick={onRescan} disabled={scanning}>
        {#if scanning}<span class="spinner" aria-hidden="true"></span> Scanning…{:else}<Icon name="scan" size={13} /> Rescan library{/if}
      </button>
    </div>
  {/if}

  <div class="footer">
    <button class="icon-btn" onclick={onOpenZen} title="Zen mode (Z)" aria-label="Enter Zen mode">
      <Icon name="sparkles" size={17} />
    </button>
    <button class="icon-btn" onclick={onOpenShortcuts} title="Keyboard shortcuts (?)" aria-label="Keyboard shortcuts">
      <Icon name="keyboard" size={17} />
    </button>
    <button class="icon-btn" class:is-accent={activeNav === "settings"} onclick={onOpenSettings} title="Settings" aria-label="Settings">
      <Icon name="settings" size={17} />
    </button>
    <button class="icon-btn collapse" onclick={onToggleCollapse} title={collapsed ? "Expand sidebar (Ctrl B)" : "Collapse sidebar (Ctrl B)"} aria-label={collapsed ? "Expand sidebar" : "Collapse sidebar"}>
      <Icon name="panel-left" size={17} />
    </button>
  </div>
</aside>

<style>
  .sidebar {
    width: var(--sidebar-w);
    height: 100%;
    display: flex;
    flex-direction: column;
    gap: 4px;
    padding: 14px 12px 12px;
    background: var(--ink);
    border-right: 1px solid var(--line);
    transition: width 0.22s cubic-bezier(0.2, 0, 0, 1);
    overflow: hidden;
  }
  .sidebar.rail { width: var(--rail-w); padding-inline: 10px; }

  .brand { display: flex; align-items: center; gap: 10px; padding: 6px 8px 14px; text-align: left; border-radius: var(--r-m); }
  .brand:hover { background: rgba(255, 255, 255, 0.05); }
  .brand-mark {
    flex: 0 0 36px; width: 36px; height: 36px;
    display: flex; align-items: flex-end; gap: 3px; padding: 4px 2px;
  }
  .brand-mark span { flex: 1; border-radius: 2px; background: var(--accent); }
  .brand-mark span:nth-child(1) { height: 38%; }
  .brand-mark span:nth-child(2) { height: 82%; }
  .brand-mark span:nth-child(3) { height: 100%; }
  .brand-mark span:nth-child(4) { height: 58%; }
  .brand-mark span:nth-child(5) { height: 74%; }
  .brand-text { display: flex; flex-direction: column; line-height: 1.15; }
  .brand-text strong { font-family: var(--serif); font-size: 16.5px; letter-spacing: 0.01em; }
  .brand-text small { font-size: 10.5px; color: var(--text-3); }

  .nav { display: flex; flex-direction: column; gap: 2px; }
  .nav-item {
    display: flex; align-items: center; gap: 12px;
    height: 38px; padding: 0 12px;
    border-radius: var(--r-m);
    color: var(--text-2);
    font-size: 13.5px; font-weight: 500;
    border: 1px solid transparent;
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
    white-space: nowrap;
  }
  .rail .nav-item { justify-content: center; padding: 0; }
  .nav-item:hover { background: rgba(255, 255, 255, 0.05); color: var(--text); }
  .nav-item.active {
    background: transparent;
    border-color: transparent;
    color: #ffffff;
  }
  .nav-item.active:hover { background: var(--faint); }
  .rail .now-playing { padding: 0; }
  .now-playing .eq { margin: 0 3px; }

  .shelf-label { padding: 14px 12px 4px; }
  .shelves { display: flex; flex-direction: column; gap: 1px; }
  .shelf {
    display: flex; align-items: center; gap: 10px;
    height: 32px; padding: 0 12px;
    border-radius: var(--r-s);
    color: var(--text-2); font-size: 12px;
    transition: background 0.15s ease, color 0.15s ease;
  }
  .shelf span { flex: 1; text-align: left; }
  .shelf em { font-style: normal; font-size: 10.5px; color: var(--text-3); font-variant-numeric: tabular-nums; }
  .shelf:hover { background: rgba(255, 255, 255, 0.05); color: var(--text); }

  .spacer { flex: 1; }

  .folder-card {
    margin: 0 2px 10px;
    padding: 10px 12px;
    border-radius: var(--r-m);
    background: var(--raised);
    border: 1px solid var(--line);
  }
  .folder-path { display: flex; align-items: center; gap: 8px; font-size: 11px; color: var(--text-2); margin-bottom: 8px; }
  .folder-path span { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; direction: rtl; }
  .rescan {
    width: 100%; height: 28px;
    display: flex; align-items: center; justify-content: center; gap: 7px;
    border-radius: var(--r-s);
    border: 1px solid var(--line-2);
    font-size: 11.5px; font-weight: 600; color: var(--text-2);
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .rescan:hover:not(:disabled) { color: var(--text); border-color: var(--line-3); background: var(--raised-hover); }
  .spinner { width: 11px; height: 11px; border: 2px solid var(--line-2); border-top-color: var(--accent-2); border-radius: 50%; animation: spin 0.8s linear infinite; }
  @keyframes spin { to { transform: rotate(360deg); } }

  .footer { display: flex; align-items: center; gap: 2px; padding: 2px 2px 0; border-top: 1px solid var(--line); padding-top: 10px; }
  .collapse { margin-left: auto; }
</style>
