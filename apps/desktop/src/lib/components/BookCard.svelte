<script lang="ts">
  import Icon from "../Icon.svelte";
  import { resolveCoverSrc, handleCoverError } from "../format";
  import type { BookSummary } from "../types";

  let {
    book,
    layout = "grid",
    onOpen,
    onToggleFavorite,
  }: {
    book: BookSummary;
    layout?: "grid" | "list";
    onOpen: (book: BookSummary) => void;
    onToggleFavorite?: (book: BookSummary) => void;
  } = $props();

  const cover = $derived(resolveCoverSrc(book.cover_art_path));
  const progress = $derived(
    book.duration_ms > 0 ? Math.min(100, Math.round(((book.resume_position_ms ?? 0) / book.duration_ms) * 100)) : 0
  );
  const started = $derived(progress > 0);
</script>

{#if layout === "grid"}
  <button class="card lift" onclick={() => onOpen(book)} title={book.title} aria-label={`Open ${book.title}`}>
    <div class="cover">
      {#if cover}
        <img src={cover} alt="" loading="lazy" onerror={(e) => handleCoverError(e, book.cover_art_path)} />
        <div class="cover-fallback fb-hidden" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
      {:else}
        <div class="cover-fallback" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
      {/if}
      {#if onToggleFavorite}
        <span
          class="fav"
          class:on={book.is_favorite}
          role="button"
          tabindex="0"
          title={book.is_favorite ? "Remove from favorites" : "Add to favorites"}
          aria-pressed={book.is_favorite}
          onclick={(e) => { e.stopPropagation(); onToggleFavorite?.(book); }}
          onkeydown={(e) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); e.stopPropagation(); onToggleFavorite?.(book); } }}
        >
          <Icon name={book.is_favorite ? "heart-fill" : "heart"} size={16} />
        </span>
      {/if}
      <div class="glow" aria-hidden="true"></div>
    </div>
    <strong class="title">{book.title}</strong>
    <span class="author">{book.author ?? "Unknown author"}</span>
    {#if started}
      <div class="progress" aria-hidden="true"><div class="hairline-track"><div class="hairline-fill" style={`width: ${progress}%`}></div></div></div>
    {/if}
  </button>
{:else}
  <div class="row">
    <button class="row-main" onclick={() => onOpen(book)} title={book.title}>
      <div class="row-cover">
        {#if cover}
          <img src={cover} alt="" loading="lazy" onerror={(e) => handleCoverError(e, book.cover_art_path)} />
          <div class="cover-fallback fb-hidden" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
        {:else}
          <div class="cover-fallback" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
        {/if}
      </div>
      <span class="row-text">
        <strong class="title">{book.title}</strong>
        <span class="author">{book.author ?? "Unknown author"}{#if book.narrator} · read by {book.narrator}{/if}</span>
      </span>
    </button>
    {#if started}
      <div class="row-progress" title={`${progress}% complete`}>
        <div class="hairline-track"><div class="hairline-fill" style={`width: ${progress}%`}></div></div>
        <small>{progress}%</small>
      </div>
    {:else}
      <small class="row-new">Not started</small>
    {/if}
    {#if onToggleFavorite}
      <button class="icon-btn fav-btn" class:is-accent={book.is_favorite} onclick={() => onToggleFavorite?.(book)} title={book.is_favorite ? "Remove from favorites" : "Add to favorites"} aria-pressed={book.is_favorite} aria-label={book.is_favorite ? "Remove from favorites" : "Add to favorites"}>
        <Icon name={book.is_favorite ? "heart-fill" : "heart"} size={17} />
      </button>
    {/if}
  </div>
{/if}

<style>
  .card {
    display: flex; flex-direction: column; align-items: stretch;
    text-align: left; gap: 7px;
    padding: 10px 10px 12px;
    border-radius: var(--r-l);
    border: 1px solid transparent;
    background: transparent;
    transition: background 0.25s ease, border-color 0.25s ease;
  }
  .card:hover { background: var(--faint); border-color: var(--line); }
  .cover {
    position: relative;
    aspect-ratio: 2 / 3;
    border-radius: var(--r-m);
    overflow: hidden;
    border: 1px solid var(--line-2);
    box-shadow: var(--shadow-1);
    background: var(--raised);
  }
  .cover img, .row-cover img { width: 100%; height: 100%; object-fit: cover; }
  .cover-fallback { position: absolute; inset: 0; display: grid; place-items: center; font-size: 54px; }
  .fb-hidden { display: none; }
  .glow {
    position: absolute; inset: auto 0 0 0; height: 46%;
    background: linear-gradient(180deg, transparent, rgba(0, 0, 0, 0.55)); /* taste-skill-ignore: cover scrim */
    opacity: 0.9;
  }
  .fav {
    position: absolute; top: 8px; right: 8px;
    width: 30px; height: 30px;
    display: grid; place-items: center;
    border-radius: var(--r-pill);
    background: rgba(11, 9, 22, 0.55);
    border: 1px solid rgba(255, 255, 255, 0.12);
    color: #ffffff;
    opacity: 0;
    transition: opacity 0.2s ease, transform 0.15s ease;
  }
  .card:hover .fav, .fav.on { opacity: 1; }
  .fav:hover { transform: scale(1.12); }
  .fav.on { color: #ffffff; }
  .title { font-size: 13px; font-weight: 600; line-height: 1.3; color: var(--text); display: -webkit-box; -webkit-line-clamp: 2;
    line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; }
  .author { font-size: 11px; color: var(--text-3); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .progress { padding: 0 2px; }

  .row {
    display: flex; align-items: center; gap: 14px;
    padding: 8px 12px;
    border-radius: var(--r-m);
    border: 1px solid transparent;
    transition: background 0.2s ease, border-color 0.2s ease;
  }
  .row:hover { background: var(--raised); border-color: var(--line); }
  .row-main { display: flex; align-items: center; gap: 12px; flex: 1; min-width: 0; text-align: left; }
  .row-cover { position: relative; width: 44px; height: 66px; border-radius: 6px; overflow: hidden; border: 1px solid var(--line-2); flex: 0 0 44px; font-size: 22px; }
  .row-text { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
  .row-progress { width: 140px; display: flex; align-items: center; gap: 8px; }
  .row-progress small { color: var(--text-3); font-size: 10.5px; font-variant-numeric: tabular-nums; width: 32px; }
  .row-progress .hairline-track { flex: 1; }
  .row-new { color: var(--text-3); font-size: 11px; width: 140px; }
  .fav-btn { color: var(--text-3); }
  .fav-btn.is-accent { color: #ffffff; }
</style>
