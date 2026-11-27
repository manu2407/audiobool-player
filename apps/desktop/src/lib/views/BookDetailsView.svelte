<script lang="ts">
  import Icon from "../Icon.svelte";
  import { formatTime, formatSize, resolveCoverSrc, handleCoverError } from "../format";
  import type { BookDetail, BookSummary, Bookmark } from "../types";

  let {
    detail = null,
    loading = false,
    bookmarks = [],
    playing = false,
    isCurrent = false,
    onBack,
    onTogglePlay,
    onToggleFavorite,
    onSeekAbsolute,
    onAddBookmark,
    onDeleteBookmark,
  }: {
    detail?: BookDetail | null;
    loading?: boolean;
    bookmarks?: Bookmark[];
    playing?: boolean;
    isCurrent?: boolean;
    onBack: () => void;
    onTogglePlay: (book: BookSummary) => void;
    onToggleFavorite: (book: BookSummary) => void;
    onSeekAbsolute: (ms: number) => void;
    onAddBookmark: () => void;
    onDeleteBookmark: (id: number) => void;
  } = $props();

  let tab = $state<"chapters" | "bookmarks" | "details">("chapters");

  const book = $derived(detail?.book ?? null);
  const chapters = $derived(detail?.chapters ?? []);
  const cover = $derived(resolveCoverSrc(book?.cover_art_path ?? null));
  const progress = $derived(
    book && book.duration_ms > 0 ? Math.min(100, Math.round(((book.resume_position_ms ?? 0) / book.duration_ms) * 100)) : 0
  );
  const currentIndex = $derived.by(() => {
    const pos = book?.resume_position_ms ?? 0;
    let idx = -1;
    chapters.forEach((c, i) => {
      if (pos >= c.start_ms) idx = i;
    });
    return idx;
  });
  const started = $derived(progress > 0);
</script>

{#if loading && !detail}
  <div class="loading"><div class="skeleton cover-sk"></div><div class="skeleton-lines"><div class="skeleton"></div><div class="skeleton"></div></div></div>
{:else if book}
  <div class="view">
    <button class="back" onclick={onBack} title="Back to library" aria-label="Back"><Icon name="chevron-left" size={18} /></button>

    <div class="layout">
      <div class="col-side">
        <div class="cover">
          {#if cover}
            <img src={cover} alt="" onerror={(e) => handleCoverError(e, book.cover_art_path)} />
            <div class="cover-fallback fb" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
          {:else}
            <div class="cover-fallback" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
          {/if}
        </div>
        <h1 class="display title">{book.title}</h1>
        <p class="author">{book.author ?? "Unknown author"}</p>
        {#if book.series}<p class="series">{book.series}</p>{/if}

        {#if started}
          <div class="progress-block">
            <div class="progress-head"><span class="overline">Progress</span><span>{progress}%</span></div>
            <div class="hairline-track"><div class="hairline-fill" style={`width: ${progress}%`}></div></div>
            <span class="remaining">{formatTime(Math.max(0, book.duration_ms - (book.resume_position_ms ?? 0)))} left of {formatTime(book.duration_ms)}</span>
          </div>
        {/if}

        <div class="actions">
          <button class="btn-primary" onclick={() => onTogglePlay(book)}>
            <Icon name={isCurrent && playing ? "pause" : "play"} size={17} />
            {isCurrent && playing ? "Pause" : started ? "Resume" : "Play"}
          </button>
          <button class="icon-btn big" class:is-accent={book.is_favorite} onclick={() => onToggleFavorite(book)} title={book.is_favorite ? "Remove from favorites" : "Add to favorites"} aria-pressed={book.is_favorite} aria-label={book.is_favorite ? "Remove from favorites" : "Add to favorites"}>
            <Icon name={book.is_favorite ? "heart-fill" : "heart"} size={19} />
          </button>
          <button class="icon-btn big" onclick={onAddBookmark} title="Add bookmark at current position" aria-label="Add bookmark">
            <Icon name="bookmark" size={19} />
          </button>
        </div>

        <div class="facts">
          {#if book.narrator}<div class="fact"><span class="overline">Narrator</span><span>{book.narrator}</span></div>{/if}
          <div class="fact"><span class="overline">Format</span><span>{book.format.toUpperCase()}{book.bitrate_kbps ? ` · ${book.bitrate_kbps} kbps` : ""}</span></div>
          <div class="fact"><span class="overline">Size</span><span>{formatSize(book.file_size)}</span></div>
        </div>
      </div>

      <div class="col-main">
        <div class="tabs" role="tablist">
          {#each ([
            ["chapters", `Chapters · ${chapters.length}`],
            ["bookmarks", `Bookmarks · ${bookmarks.length}`],
            ["details", "Details"],
          ] as Array<["chapters" | "bookmarks" | "details", string]>) as [id, label] (id)}
            <button role="tab" aria-selected={tab === id} class:selected={tab === id} onclick={() => (tab = id)}>{label}</button>
          {/each}
        </div>

        {#if tab === "chapters"}
          <div class="pane">
            {#each chapters as ch, i (ch.chapter_id)}
              {@const pos = book.resume_position_ms ?? 0}
              {@const done = pos >= ch.end_ms}
              {@const current = i === currentIndex}
              <button class="chapter" class:current class:done onclick={() => onSeekAbsolute(ch.start_ms)} title={ch.title}>
                <span class="ch-num">{i + 1}</span>
                <span class="ch-title">{ch.title}</span>
                <span class="ch-dur">{formatTime(Math.max(0, ch.end_ms - ch.start_ms))}</span>
              </button>
            {:else}
              <p class="empty">This file has no chapter markers.</p>
            {/each}
          </div>
        {:else if tab === "bookmarks"}
          <div class="pane">
            {#each bookmarks as bm (bm.id)}
              <div class="bm-row">
                <button class="bm-main" onclick={() => onSeekAbsolute(bm.position_ms)} title="Jump to bookmark">
                  <Icon name="bookmark" size={14} />
                  <span class="bm-time">{formatTime(bm.position_ms)}</span>
                  {#if bm.note}<span class="bm-note">{bm.note}</span>{/if}
                </button>
                <button class="icon-btn bm-del" onclick={() => onDeleteBookmark(bm.id)} title="Delete bookmark" aria-label="Delete bookmark"><Icon name="close" size={14} /></button>
              </div>
            {:else}
              <p class="empty">No bookmarks yet — press <kbd>B</kbd> while listening.</p>
            {/each}
          </div>
        {:else}
          <div class="pane details">
            {#if book.description}
              <p class="desc">{book.description}</p>
            {:else}
              <p class="empty">No description in the file metadata.</p>
            {/if}
            <div class="details-grid">
              {#each [
                ["Author", book.author],
                ["Narrator", book.narrator],
                ["Publisher", book.publisher],
                ["Genre", book.genre],
                ["Series", book.series],
                ["Year", book.year],
                ["Duration", formatTime(book.duration_ms)],
                ["Added", new Date(book.added_at).toLocaleDateString()],
              ] as [k, v] (k)}
                {#if v}
                  <div class="dg-row"><span class="overline">{k}</span><span>{v}</span></div>
                {/if}
              {/each}
            </div>
          </div>
        {/if}
      </div>
    </div>
  </div>
{:else}
  <div class="empty-view"><p>That book is no longer in the library.</p><button class="btn-ghost" onclick={onBack}><Icon name="chevron-left" size={15} /> Back to library</button></div>
{/if}

<style>
  .view { height: 100%; overflow-y: auto; padding: 18px 30px 20px; position: relative; }
  .back { position: absolute; top: 18px; left: 22px; width: 34px; height: 34px; display: grid; place-items: center; border-radius: var(--r-pill); color: var(--text-2); border: 1px solid var(--line-2); }
  .back:hover { color: var(--text); background: var(--raised); }

  .layout { display: grid; grid-template-columns: 340px minmax(0, 1fr); gap: 34px; max-width: 1180px; margin: 0 auto; padding-top: 30px; }

  .cover { position: relative; aspect-ratio: 2 / 3; max-width: 300px; border-radius: var(--r-l); overflow: hidden; border: 1px solid var(--line-2); box-shadow: var(--shadow-2); font-size: 80px; }
  .cover img { width: 100%; height: 100%; object-fit: cover; }
  .cover-fallback { position: absolute; inset: 0; display: grid; place-items: center; font-family: var(--serif); font-weight: 700; color: #e6e6e6; background: #161616; }
  .fb { display: none; }

  .title { font-size: 25px; margin-top: 18px; line-height: 1.2; }
  .author { color: var(--text-2); font-size: 13px; margin-top: 6px; }
  .series { color: var(--text-3); font-size: 11px; margin-top: 2px; font-style: italic; }

  .progress-block { margin-top: 16px; display: flex; flex-direction: column; gap: 6px; }
  .progress-head { display: flex; justify-content: space-between; font-size: 11px; color: var(--text-2); }
  .remaining { font-size: 10.5px; color: var(--text-3); font-variant-numeric: tabular-nums; }

  .actions { display: flex; align-items: center; gap: 8px; margin-top: 18px; }
  .icon-btn.big { width: 42px; height: 42px; border: 1px solid var(--line-2); }

  .facts { margin-top: 18px; display: flex; flex-direction: column; gap: 8px; border-top: 1px solid var(--line); padding-top: 14px; }
  .fact { display: flex; justify-content: space-between; gap: 14px; font-size: 11px; color: var(--text-2); }

  .col-main { min-width: 0; }
  .tabs { display: inline-flex; gap: 4px; padding: 4px; border: 1px solid var(--line-2); border-radius: var(--r-pill); background: var(--raised); }
  .tabs button { height: 32px; padding: 0 16px; border-radius: var(--r-pill); font-size: 11.5px; font-weight: 600; color: var(--text-3); transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease; }
  .tabs button.selected { background: #ffffff; color: #111111; }

  .pane { margin-top: 14px; display: flex; flex-direction: column; gap: 2px; }
  .chapter {
    display: grid; grid-template-columns: 30px minmax(0, 1fr) auto; gap: 10px; align-items: center;
    padding: 8px 12px; border-radius: var(--r-s); text-align: left;
    border: 1px solid transparent;
    transition: background 0.15s ease;
  }
  .chapter:hover { background: var(--raised); }
  .chapter.current { background: var(--faint); border-color: var(--line-2); }
  .chapter.done .ch-title { color: var(--text-3); }
  .ch-num { font-size: 10.5px; color: var(--text-3); text-align: center; font-variant-numeric: tabular-nums; }
  .chapter.current .ch-num { color: var(--accent-2); }
  .ch-title { font-size: 12px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .ch-dur { font-size: 10.5px; color: var(--text-3); font-variant-numeric: tabular-nums; }

  .bm-row { display: flex; align-items: center; border-radius: var(--r-s); }
  .bm-row:hover { background: var(--raised); }
  .bm-main { flex: 1; display: flex; gap: 10px; align-items: center; padding: 8px 12px; text-align: left; min-width: 0; }
  .bm-time { color: var(--accent-2); font-size: 11px; font-variant-numeric: tabular-nums; }
  .bm-note { color: var(--text-2); font-size: 11px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .bm-del { opacity: 0.55; }
  .bm-del:hover { opacity: 1; color: var(--danger); }

  .empty { color: var(--text-3); font-size: 12px; padding: 34px 10px; text-align: center; line-height: 1.7; }
  kbd { padding: 1px 6px; border: 1px solid var(--line-2); border-radius: 4px; font-size: 10px; background: var(--raised); }

  .details { gap: 16px; }
  .desc { color: var(--text-2); font-size: 13px; line-height: 1.7; white-space: pre-wrap; }
  .details-grid { display: flex; flex-direction: column; gap: 10px; }
  .dg-row { display: flex; justify-content: space-between; gap: 20px; font-size: 12px; color: var(--text-2); border-bottom: 1px solid var(--line); padding-bottom: 8px; }

  .loading, .empty-view { height: 100%; display: flex; align-items: center; justify-content: center; gap: 30px; color: var(--text-3); flex-direction: column; }
  .skeleton { border-radius: var(--r-m); background: var(--raised-hover); }
  .cover-sk { width: 240px; aspect-ratio: 2 / 3; }
  .skeleton-lines { display: flex; flex-direction: column; gap: 10px; }
  .skeleton-lines .skeleton { width: 220px; height: 18px; }

  @media (max-width: 880px) { .layout { grid-template-columns: 1fr; } }
</style>
