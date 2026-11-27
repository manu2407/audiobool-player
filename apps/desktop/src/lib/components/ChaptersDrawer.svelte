<script lang="ts">
  import Icon from "../Icon.svelte";
  import { formatTime } from "../format";
  import type { Chapter, Bookmark } from "../types";

  let {
    open = false,
    bookTitle = "",
    chapters = [],
    bookmarks = [],
    positionMs = 0,
    playing = false,
    onClose,
    onJumpChapter,
    onJumpBookmark,
    onAddBookmark,
    onDeleteBookmark,
  }: {
    open?: boolean;
    bookTitle?: string;
    chapters?: Chapter[];
    bookmarks?: Bookmark[];
    positionMs?: number;
    playing?: boolean;
    onClose: () => void;
    onJumpChapter: (chapter: Chapter) => void;
    onJumpBookmark: (bookmark: Bookmark) => void;
    onAddBookmark: () => void;
    onDeleteBookmark: (id: number) => void;
  } = $props();

  let tab = $state<"chapters" | "bookmarks">("chapters");
  let filter = $state("");

  const currentIndex = $derived.by(() => {
    let idx = -1;
    chapters.forEach((c, i) => {
      if (positionMs >= c.start_ms) idx = i;
    });
    return idx;
  });
  const shown = $derived.by(() => {
    const q = filter.trim().toLowerCase();
    if (!q) return chapters;
    return chapters.filter((c, i) => c.title.toLowerCase().includes(q) || String(i + 1).includes(q));
  });

  function originalIndex(ch: Chapter): number {
    return chapters.findIndex((c) => c.chapter_id === ch.chapter_id);
  }
</script>

{#if open}
  <div class="drawer-backdrop" role="presentation" onclick={onClose} onkeydown={() => {}}></div>
  <div class="drawer zen-panel" role="dialog" aria-label="Chapters and bookmarks">
    <header class="head">
      <div class="head-text">
        <span class="overline">In this book</span>
        <strong title={bookTitle}>{bookTitle}</strong>
      </div>
      <button class="icon-btn" onclick={onClose} title="Close" aria-label="Close chapters">
        <Icon name="close" size={18} />
      </button>
    </header>

    <div class="tabs" role="tablist">
      <button role="tab" aria-selected={tab === "chapters"} class:selected={tab === "chapters"} onclick={() => (tab = "chapters")}>
        Chapters <em>{chapters.length}</em>
      </button>
      <button role="tab" aria-selected={tab === "bookmarks"} class:selected={tab === "bookmarks"} onclick={() => (tab = "bookmarks")}>
        Bookmarks <em>{bookmarks.length}</em>
      </button>
    </div>

    {#if tab === "chapters"}
      {#if chapters.length > 8}
        <label class="filter">
          <Icon name="search" size={13} />
          <input type="search" placeholder="Filter chapters…" bind:value={filter} aria-label="Filter chapters" />
        </label>
      {/if}
      <div class="list">
        {#each shown as ch (ch.chapter_id)}
          {@const idx = originalIndex(ch)}
          {@const done = positionMs >= ch.end_ms}
          {@const current = idx === currentIndex}
          <button class="row" class:current class:done onclick={() => onJumpChapter(ch)} title={ch.title}>
            <span class="num">{idx + 1}</span>
            <span class="title">{ch.title}</span>
            {#if current && playing}
              <span class="eq" aria-hidden="true"><span></span><span></span><span></span></span>
            {:else}
              <span class="dur">{formatTime(Math.max(0, ch.end_ms - ch.start_ms))}</span>
            {/if}
          </button>
        {:else}
          <p class="empty">No chapters match “{filter}”.</p>
        {/each}
      </div>
    {:else}
      <div class="list">
        {#each bookmarks as bm (bm.id)}
          <div class="bm-row">
            <button class="bm-main" onclick={() => onJumpBookmark(bm)} title="Jump to bookmark">
              <Icon name="bookmark" size={14} />
              <span class="bm-time">{formatTime(bm.position_ms)}</span>
              {#if bm.note}<span class="bm-note">{bm.note}</span>{/if}
            </button>
            <button class="icon-btn bm-del" onclick={() => onDeleteBookmark(bm.id)} title="Delete bookmark" aria-label="Delete bookmark">
              <Icon name="close" size={14} />
            </button>
          </div>
        {:else}
          <p class="empty">No bookmarks in this book yet.<br />Press <kbd>B</kbd> while listening to save one.</p>
        {/each}
      </div>
      <button class="add-bm" onclick={onAddBookmark}>
        <Icon name="bookmark" size={14} /> Add bookmark at current position
      </button>
    {/if}
  </div>
{/if}

<style>
  .drawer-backdrop { position: fixed; inset: 0; z-index: 55; background: rgba(5, 4, 12, 0.45); }
  .drawer {
    position: fixed; z-index: 56;
    top: 12px; bottom: 12px; right: 12px;
    width: 380px; max-width: calc(100vw - 24px);
    display: flex; flex-direction: column;
    padding: 16px;
    border-radius: var(--r-l);
    animation: drawer-in 0.28s cubic-bezier(0.2, 0.8, 0.25, 1);
  }
  @keyframes drawer-in { from { opacity: 0; transform: translateX(30px); } to { opacity: 1; transform: none; } }

  .head { display: flex; align-items: center; gap: 10px; padding-bottom: 12px; border-bottom: 1px solid var(--line); }
  .head-text { flex: 1; min-width: 0; display: flex; flex-direction: column; gap: 3px; }
  .head-text strong { font-family: var(--serif); font-size: 15.5px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

  .tabs { display: grid; grid-template-columns: 1fr 1fr; gap: 4px; padding: 12px 0 10px; border-bottom: 1px solid var(--line); }
  .tabs button {
    height: 34px; border-radius: var(--r-s);
    font-size: 12px; font-weight: 600; color: var(--text-3);
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .tabs button em { font-style: normal; font-size: 10px; color: var(--text-3); margin-left: 4px; }
  .tabs button:hover { color: var(--text); }
  .tabs button.selected { background: transparent; color: #ffffff; box-shadow: inset 0 -2px 0 #ffffff; }

  .filter { display: flex; align-items: center; gap: 8px; margin: 10px 0 2px; padding: 0 10px; height: 32px; border-radius: var(--r-s); border: 1px solid var(--line-2); color: var(--text-3); }
  .filter input { flex: 1; background: none; border: 0; outline: none; color: var(--text); font-size: 12px; }

  .list { flex: 1; overflow-y: auto; padding: 10px 2px; display: flex; flex-direction: column; gap: 2px; }
  .row {
    display: grid; grid-template-columns: 26px minmax(0, 1fr) auto; align-items: center; gap: 8px;
    padding: 7px 10px; border-radius: var(--r-s); text-align: left;
    transition: background 0.15s ease;
    border: 1px solid transparent;
  }
  .row:hover { background: var(--raised); }
  .row.current { background: var(--faint); border-color: var(--line-2); }
  .row.done .title { color: var(--text-3); }
  .num { font-size: 10.5px; color: var(--text-3); text-align: center; font-variant-numeric: tabular-nums; }
  .row.current .num { color: var(--accent-2); }
  .title { font-size: 12.5px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .dur { font-size: 10.5px; color: var(--text-3); font-variant-numeric: tabular-nums; }

  .empty { color: var(--text-3); font-size: 12px; text-align: center; padding: 30px 16px; line-height: 1.6; }
  kbd { padding: 1px 6px; border: 1px solid var(--line-2); border-radius: 4px; font-size: 10.5px; background: var(--raised); }

  .bm-row { display: flex; align-items: center; border-radius: var(--r-s); transition: background 0.15s ease; }
  .bm-row:hover { background: var(--raised); }
  .bm-main { flex: 1; display: flex; align-items: center; gap: 10px; padding: 8px 10px; text-align: left; min-width: 0; }
  .bm-time { color: var(--accent-2); font-size: 11.5px; font-variant-numeric: tabular-nums; }
  .bm-note { color: var(--text-2); font-size: 11.5px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .bm-del { opacity: 0.55; }
  .bm-del:hover { opacity: 1; color: var(--danger); }

  .add-bm {
    display: flex; align-items: center; justify-content: center; gap: 8px;
    height: 36px; border-radius: var(--r-s);
    border: 1px dashed var(--line-2);
    color: var(--text-2); font-size: 12px; font-weight: 600;
    transition: background 0.2s ease, color 0.2s ease, border-color 0.2s ease;
  }
  .add-bm:hover { color: var(--text); border-color: var(--line-3); background: var(--faint); }
</style>
