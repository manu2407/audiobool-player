<script lang="ts">
  import Icon from "../Icon.svelte";
  import {
    DEFAULT_PLUGINS,
    FEATURED_CLASSICS,
    searchLibriVox,
    searchArchiveAudio,
    searchGutendex,
    searchOpenLibrary,
  } from "../discovery";
  import type { DiscoveryBook, DiscoveryPlugin } from "../types";

  let {
    plugins = DEFAULT_PLUGINS.map((p) => ({ ...p })),
    playingId = null,
    onTogglePlugin,
    onPlayRemoteBook,
  }: {
    plugins?: DiscoveryPlugin[];
    playingId?: string | null;
    onTogglePlugin: (id: string) => void;
    onPlayRemoteBook: (book: DiscoveryBook) => void;
  } = $props();

  let query = $state("");
  let results = $state<DiscoveryBook[]>(FEATURED_CLASSICS);
  let searching = $state(false);
  let error = $state("");
  let searched = $state(false);

  const enabled = $derived(plugins.filter((p) => p.enabled));

  async function runSearch() {
    const q = query.trim();
    if (!q) {
      results = FEATURED_CLASSICS;
      searched = false;
      return;
    }
    if (enabled.length === 0) {
      error = "Enable at least one source below.";
      results = [];
      return;
    }
    searching = true;
    error = "";
    searched = true;
    try {
      const tasks = enabled.map((p) => {
        switch (p.id) {
          case "librivox": return searchLibriVox(q);
          case "archive_org": return searchArchiveAudio(q);
          case "gutendex": return searchGutendex(q);
          case "open_library": return searchOpenLibrary(q);
        }
      });
      const settled = await Promise.allSettled(tasks);
      const merged: DiscoveryBook[] = [];
      for (const r of settled) if (r.status === "fulfilled") merged.push(...r.value);
      const failed = settled.filter((r) => r.status === "rejected").length;
      if (failed > 0 && merged.length === 0) error = "Sources are unreachable right now — check your connection.";
      else if (failed > 0) error = `${failed} source${failed > 1 ? "s" : ""} unreachable — showing what we found.`;
      results = merged;
    } finally {
      searching = false;
    }
  }

  function onKeydown(e: KeyboardEvent) {
    if (e.key === "Enter") void runSearch();
  }
</script>

<div class="view">
  <header class="head">
    <div>
      <h1 class="display">Discover</h1>
      <p class="sub">Free public-domain audio, streamed from open catalogs.</p>
    </div>
  </header>

  <label class="search">
    <Icon name="search" size={18} />
    <input
      type="search"
      placeholder="Search LibriVox, Internet Archive, Gutenberg…"
      bind:value={query}
      onkeydown={onKeydown}
      aria-label="Search open audio catalogs"
    />
    {#if query}<button class="clear" onclick={() => { query = ""; void runSearch(); }} aria-label="Clear search"><Icon name="close" size={14} /></button>{/if}
    <button class="btn-primary go" onclick={runSearch} disabled={searching}>{searching ? "Searching…" : "Search"}</button>
  </label>

  <div class="sources">
    {#each plugins as plugin (plugin.id)}
      <button
        class="source"
        class:on={plugin.enabled}
        onclick={() => onTogglePlugin(plugin.id)}
        title={plugin.description}
        aria-pressed={plugin.enabled}
      >
        <span class="dot" aria-hidden="true"></span>
        {plugin.name}
      </button>
    {/each}
  </div>

  {#if error}<p class="error">{error}</p>{/if}

  <h3 class="overline section">{searched ? `Results · ${results.length}` : "Featured classics"}</h3>

  {#if results.length === 0 && !searching}
    <div class="empty">
      <Icon name="explore" size={28} />
      <p>No results{#if query} for “{query}”{/if}.</p>
    </div>
  {/if}

  <div class="results">
    {#each results as item (item.remote_id)}
      <article class="result lift">
        <div class="result-cover">
          {#if item.cover_url}
            <img src={item.cover_url} alt="" loading="lazy" onerror={(e) => ((e.currentTarget as HTMLImageElement).style.display = "none")} />
            <div class="result-fallback" aria-hidden="true">{item.title.slice(0, 1).toUpperCase()}</div>
          {:else}
            <div class="result-fallback" aria-hidden="true">{item.title.slice(0, 1).toUpperCase()}</div>
          {/if}
        </div>
        <div class="result-body">
          <strong class="result-title" title={item.title}>{item.title}</strong>
          <span class="result-author">{item.author}</span>
          {#if item.duration_label}<span class="result-dur">{item.duration_label}</span>{/if}
          <button class="play-remote" onclick={() => onPlayRemoteBook(item)} title="Stream this audiobook" aria-label={`Stream ${item.title}`}>
            <Icon name="play" size={13} />
            {playingId === item.remote_id ? "Playing…" : "Play"}
          </button>
        </div>
      </article>
    {/each}
  </div>
</div>

<style>
  .view { height: 100%; overflow-y: auto; padding: 24px 30px 20px; }
  .head h1 { font-size: 30px; }
  .sub { color: var(--text-2); font-size: 12px; margin-top: 4px; }

  .search {
    display: flex; align-items: center; gap: 10px;
    height: 46px; padding: 0 6px 0 16px; margin-top: 16px;
    border-radius: var(--r-pill);
    border: 1px solid var(--line-2); background: var(--raised);
    color: var(--text-3);
    transition: border-color 0.2s ease, box-shadow 0.2s ease;
  }
  .search:focus-within { border-color: var(--line-3); box-shadow: 0 0 0 3px var(--faint); }
  .search input { flex: 1; min-width: 0; background: none; border: 0; outline: none; color: var(--text); font-size: 13.5px; }
  .clear { color: var(--text-3); display: grid; place-items: center; }
  .btn-primary.go { height: 36px; padding: 0 18px; }

  .sources { display: flex; gap: 8px; margin: 12px 0 4px; flex-wrap: wrap; }
  .source {
    display: flex; align-items: center; gap: 7px;
    height: 28px; padding: 0 12px; border-radius: var(--r-pill);
    border: 1px solid var(--line-2);
    font-size: 11px; font-weight: 600; color: var(--text-3);
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .source .dot { width: 7px; height: 7px; border-radius: 50%; background: var(--line-3); }
  .source.on { color: #ffffff; border-color: var(--control); background: #1c1c1c; }
  .source.on .dot { background: var(--emerald); }

  .error { color: var(--amber); font-size: 11.5px; margin-top: 10px; }
  .section { margin: 18px 0 10px; }

  .results { display: grid; grid-template-columns: repeat(auto-fill, minmax(160px, 1fr)); gap: 14px 10px; }
  .result {
    display: flex; flex-direction: column;
    border-radius: var(--r-m); overflow: hidden;
    border: 1px solid var(--line-2);
    background: var(--raised);
  }
  .result-cover { position: relative; aspect-ratio: 1 / 1; background: var(--raised-hover); }
  .result-cover img { position: absolute; inset: 0; width: 100%; height: 100%; object-fit: cover; z-index: 1; }
  .result-fallback { position: absolute; inset: 0; display: grid; place-items: center; font-family: var(--serif); font-size: 40px; color: var(--text-3); }
  .result-body { display: flex; flex-direction: column; gap: 4px; padding: 10px 12px 12px; }
  .result-title { font-size: 12px; line-height: 1.35; display: -webkit-box; -webkit-line-clamp: 2;
    line-clamp: 2; -webkit-box-orient: vertical; overflow: hidden; min-height: 32px; }
  .result-author { font-size: 10.5px; color: var(--text-3); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .result-dur { font-size: 9.5px; color: var(--text-3); font-variant-numeric: tabular-nums; }
  .play-remote {
    display: flex; align-items: center; gap: 6px;
    margin-top: 6px; height: 28px; padding: 0 12px;
    border-radius: var(--r-pill);
    border: 1px solid var(--line-2);
    font-size: 11px; font-weight: 600; color: var(--text-2);
    width: max-content;
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .play-remote:hover { color: #fff; border-color: var(--line-3); background: var(--faint); }

  .empty { display: flex; flex-direction: column; align-items: center; gap: 10px; padding: 60px 0; color: var(--text-3); }
</style>
