<script lang="ts">
  import Icon, { type IconName } from "../Icon.svelte";
  import type { BookSummary } from "../types";

  interface Command { id: string; label: string; hint: string; icon: IconName; run: () => void }

  let {
    open = false,
    books = [],
    currentBook = null,
    playing = false,
    onClose,
    onNavigate,
    onOpenBook,
    onTogglePlay,
    onNextChapter,
    onSeekRelative,
    onCycleSpeed,
    onToggleFavorite,
    onAddBookmark,
    onOpenZen,
  }: {
    open?: boolean;
    books?: BookSummary[];
    currentBook?: BookSummary | null;
    playing?: boolean;
    onClose: () => void;
    onNavigate: (view: string) => void;
    onOpenBook: (book: BookSummary) => void;
    onTogglePlay: () => void;
    onNextChapter: () => void;
    onSeekRelative: (sec: number) => void;
    onCycleSpeed: () => void;
    onToggleFavorite: () => void;
    onAddBookmark: () => void;
    onOpenZen: () => void;
  } = $props();

  let query = $state("");
  let selected = $state(0);
  let inputEl: HTMLInputElement | null = $state(null);

  $effect(() => {
    if (open) {
      query = "";
      selected = 0;
      // Wait for render, then focus.
      queueMicrotask(() => inputEl?.focus());
    }
  });

  const commands = $derived.by<Command[]>(() => {
    const go = (view: string, label: string, icon: IconName): Command => ({
      id: `nav-${view}`, label, hint: "Navigate", icon, run: () => { onNavigate(view); onClose(); },
    });
    const list: Command[] = [
      go("library", "Go to Library", "book-open"),
      go("discover", "Go to Discover", "explore"),
      go("player", "Open Now Playing", "disc"),
      go("history", "Go to History", "history"),
      go("collections", "Go to Collections", "star"),
      go("settings", "Open Settings", "settings"),
      { id: "zen", label: "Enter Zen mode", hint: "Player", icon: "sparkles", run: () => { onOpenZen(); onClose(); } },
      { id: "toggle-play", label: playing ? "Pause" : "Play", hint: "Space", icon: playing ? "pause" : "play", run: () => { onTogglePlay(); onClose(); } },
      { id: "next-chapter", label: "Next chapter", hint: "→", icon: "skip-forward", run: () => { onNextChapter(); onClose(); } },
      { id: "back-15", label: "Back 15 seconds", hint: "←", icon: "rotate-ccw", run: () => { onSeekRelative(-15); onClose(); } },
      { id: "fwd-30", label: "Forward 30 seconds", hint: "→", icon: "rotate-cw", run: () => { onSeekRelative(30); onClose(); } },
      { id: "speed", label: "Cycle playback speed", hint: "Speed", icon: "speed", run: () => { onCycleSpeed(); onClose(); } },
    ];
    if (currentBook) {
      list.push(
        { id: "fav", label: currentBook.is_favorite ? "Remove from favorites" : "Save to favorites", hint: "F", icon: currentBook.is_favorite ? "heart-fill" : "heart", run: () => { onToggleFavorite(); onClose(); } },
        { id: "bm", label: "Add bookmark at current position", hint: "B", icon: "bookmark", run: () => { onAddBookmark(); onClose(); } },
      );
    }
    return list;
  });

  const bookMatches = $derived.by(() => {
    const q = query.trim().toLowerCase();
    if (!q) return [];
    return books
      .filter((b) => b.title.toLowerCase().includes(q) || (b.author ?? "").toLowerCase().includes(q))
      .slice(0, 5);
  });

  const filtered = $derived.by(() => {
    const q = query.trim().toLowerCase();
    if (!q) return commands;
    return commands.filter((c) => c.label.toLowerCase().includes(q));
  });

  const flat = $derived([
    ...filtered.map((c) => ({ kind: "cmd" as const, cmd: c })),
    ...bookMatches.map((b) => ({ kind: "book" as const, book: b })),
  ]);

  function move(delta: number) {
    if (flat.length === 0) return;
    selected = (selected + delta + flat.length) % flat.length;
  }

  function activate() {
    const item = flat[selected];
    if (!item) return;
    if (item.kind === "cmd") item.cmd.run();
    else { onOpenBook(item.book); onClose(); }
  }

  function onKeydown(e: KeyboardEvent) {
    if (e.key === "ArrowDown") { e.preventDefault(); move(1); }
    else if (e.key === "ArrowUp") { e.preventDefault(); move(-1); }
    else if (e.key === "Enter") { e.preventDefault(); activate(); }
    else if (e.key === "Escape") { e.preventDefault(); onClose(); }
  }
</script>

{#if open}
  <div class="palette-backdrop" role="presentation" onclick={onClose} onkeydown={() => {}}>
    <div class="palette zen-panel" role="dialog" aria-label="Command palette" tabindex="-1">
      <div class="palette-input">
        <Icon name="search" size={17} />
        <input
          bind:this={inputEl}
          bind:value={query}
          onkeydown={onKeydown}
          type="text"
          placeholder="Search commands, books, actions…"
          aria-label="Command palette"
          aria-expanded="true"
          role="combobox"
          aria-controls="palette-list"
          aria-activedescendant={flat[selected] ? `palette-item-${selected}` : undefined}
          spellcheck="false"
          autocomplete="off"
        />
        <kbd>Esc</kbd>
      </div>
      <div class="palette-list" id="palette-list" role="listbox">
        {#if flat.length === 0}
          <p class="palette-empty">Nothing matches “{query}”.</p>
        {:else}
          {#each flat as item, i (item.kind === "cmd" ? item.cmd.id : item.book.book_id)}
            <button
              id={`palette-item-${i}`}
              role="option"
              aria-selected={selected === i}
              class="palette-item"
              class:selected={selected === i}
              onmouseenter={() => (selected = i)}
              onclick={() => {
                selected = i;
                activate();
              }}
            >
              {#if item.kind === "cmd"}
                <Icon name={item.cmd.icon} size={16} />
                <span class="item-label">{item.cmd.label}</span>
                <kbd>{item.cmd.hint}</kbd>
              {:else}
                <Icon name="book-open" size={16} />
                <span class="item-label">{item.book.title}<small class="item-sub">{item.book.author ?? "Unknown author"}</small></span>
                <kbd>Open</kbd>
              {/if}
            </button>
          {/each}
        {/if}
      </div>
      <footer class="palette-foot">
        <span><kbd>↑↓</kbd> navigate</span>
        <span><kbd>↵</kbd> run</span>
        <span><kbd>esc</kbd> close</span>
      </footer>
    </div>
  </div>
{/if}

<style>
  .palette-backdrop {
    position: fixed; inset: 0; z-index: 70;
    display: flex; justify-content: center; align-items: flex-start;
    padding-top: 14vh;
    background: rgba(0, 0, 0, 0.6);
  }
  .palette {
    width: min(560px, calc(100vw - 40px));
    max-height: 62vh;
    display: flex; flex-direction: column;
    overflow: hidden;
    padding: 0;
    animation: palette-in 0.18s ease;
  }
  @keyframes palette-in { from { opacity: 0; transform: translateY(-8px) scale(0.98); } to { opacity: 1; transform: none; } }

  .palette-input { display: flex; align-items: center; gap: 10px; padding: 13px 14px; border-bottom: 1px solid var(--line); color: var(--text-3); }
  .palette-input input { flex: 1; background: none; border: 0; outline: none; color: var(--text); font-size: 15px; }
  kbd { padding: 2px 6px; border: 1px solid var(--line-2); border-radius: 4px; font-size: 10px; color: var(--text-3); background: var(--raised); }

  .palette-list { overflow-y: auto; padding: 6px; }
  .palette-empty { color: var(--text-3); font-size: 12.5px; text-align: center; padding: 26px 0; }
  .palette-item {
    width: 100%; display: flex; align-items: center; gap: 11px;
    padding: 9px 10px; border-radius: var(--r-s); text-align: left;
    color: var(--text-2); border: 1px solid transparent;
    transition: background 0.1s ease, color 0.1s ease;
  }
  .palette-item.selected { background: var(--faint); color: var(--text); border-color: var(--line-2); }
  .item-label { flex: 1; min-width: 0; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .item-sub { display: block; font-size: 10.5px; color: var(--text-3); }

  .palette-foot { display: flex; gap: 16px; padding: 9px 14px; border-top: 1px solid var(--line); color: var(--text-3); font-size: 10.5px; }
</style>
