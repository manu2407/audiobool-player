<script lang="ts">
  import Icon from "../Icon.svelte";
  import BookCard from "../components/BookCard.svelte";
  import { formatTime, resolveCoverSrc, handleCoverError } from "../format";
  import type { BookSummary } from "../types";

  let {
    books = [],
    filter = "all",
    collection = null,
    scanning = false,
    onFilterChange,
    onOpenBook,
    onToggleFavorite,
    onPickFolder,
  }: {
    books?: BookSummary[];
    filter?: "all" | "progress" | "favorites" | "completed";
    collection?: { id: string; name: string; bookIds: string[] } | null;
    scanning?: boolean;
    onFilterChange: (filter: "all" | "progress" | "favorites" | "completed") => void;
    onOpenBook: (book: BookSummary) => void;
    onToggleFavorite: (book: BookSummary) => void;
    onPickFolder: () => void;
  } = $props();

  let query = $state("");
  let layout = $state<"grid" | "list">("grid");

  const isComplete = (b: BookSummary) => b.duration_ms > 0 && (b.resume_position_ms ?? 0) >= b.duration_ms - 60_000;
  const isStarted = (b: BookSummary) => (b.resume_position_ms ?? 0) > 30_000;
  const resumeBook = $derived(
    [...books]
      .filter((b) => isStarted(b) && !isComplete(b))
      .sort((a, b) => (b.last_played_at ?? 0) - (a.last_played_at ?? 0))[0] ?? null
  );
  const resumeProgress = $derived(
    resumeBook && resumeBook.duration_ms > 0
      ? Math.min(100, Math.round(((resumeBook.resume_position_ms ?? 0) / resumeBook.duration_ms) * 100))
      : 0
  );
  const resumeRemaining = $derived(
    resumeBook ? Math.max(0, resumeBook.duration_ms - (resumeBook.resume_position_ms ?? 0)) : 0
  );

  const filtered = $derived.by(() => {
    let list = collection
      ? books.filter((b) => collection.bookIds.includes(b.book_id))
      : [...books];
    if (filter === "progress") list = list.filter((b) => isStarted(b) && !isComplete(b));
    else if (filter === "favorites") list = list.filter((b) => b.is_favorite);
    else if (filter === "completed") list = list.filter(isComplete);
    const q = query.trim().toLowerCase();
    if (q) list = list.filter((b) => b.title.toLowerCase().includes(q) || (b.author ?? "").toLowerCase().includes(q) || (b.series ?? "").toLowerCase().includes(q));
    return list.sort((a, b) => (b.last_played_at ?? b.added_at ?? 0) - (a.last_played_at ?? a.added_at ?? 0));
  });

  const pills: Array<{ id: "all" | "progress" | "favorites" | "completed"; label: string }> = [
    { id: "all", label: "All" },
    { id: "progress", label: "In progress" },
    { id: "favorites", label: "Favorites" },
    { id: "completed", label: "Completed" },
  ];
</script>

<div class="view">
  {#if resumeBook}
    {@const cover = resolveCoverSrc(resumeBook.cover_art_path)}
    <button class="resume-bar" onclick={() => onOpenBook(resumeBook)} aria-label={`Resume ${resumeBook.title}`}>
      <span class="resume-cover">
        {#if cover}
          <img src={cover} alt="" onerror={(e) => handleCoverError(e, resumeBook.cover_art_path)} />
          <span class="cover-fallback fb" aria-hidden="true">{resumeBook.title.slice(0, 1).toUpperCase()}</span>
        {:else}
          <span class="cover-fallback" aria-hidden="true">{resumeBook.title.slice(0, 1).toUpperCase()}</span>
        {/if}
      </span>
      <span class="resume-text">
        <span class="overline">Continue listening</span>
        <strong>{resumeBook.title}</strong>
        <small>{resumeBook.author ?? "Unknown author"} · {resumeProgress}% · {formatTime(resumeRemaining)} left</small>
      </span>
      <span class="resume-track" aria-hidden="true"><span class="hairline-track"><span class="hairline-fill" style={`width: ${resumeProgress}%`}></span></span></span>
      <span class="btn-primary resume-cta"><Icon name="play" size={14} /> Resume</span>
    </button>
  {/if}

  <header class="head">
    <div class="head-title">
      <h1 class="display">{collection?.name ?? "Library"}</h1>
      <span class="count">{filtered.length} {filtered.length === 1 ? "book" : "books"}</span>
    </div>
    <div class="head-controls">
      <label class="search">
        <Icon name="search" size={15} />
        <input type="search" placeholder="Search title, author, series…" bind:value={query} aria-label="Search your library" />
        {#if query}<button class="clear" onclick={() => (query = "")} aria-label="Clear search"><Icon name="close" size={13} /></button>{/if}
      </label>
      <div class="layout-toggle" role="group" aria-label="Layout">
        <button class:active={layout === "grid"} onclick={() => (layout = "grid")} title="Grid view" aria-label="Grid view" aria-pressed={layout === "grid"}><Icon name="grid" size={16} /></button>
        <button class:active={layout === "list"} onclick={() => (layout = "list")} title="List view" aria-label="List view" aria-pressed={layout === "list"}><Icon name="list" size={16} /></button>
      </div>
    </div>
  </header>

  <div class="pills" role="tablist">
    {#each pills as pill (pill.id)}
      <button role="tab" aria-selected={filter === pill.id} class="pill" class:active={filter === pill.id} onclick={() => onFilterChange(pill.id)}>{pill.label}</button>
    {/each}
  </div>

  {#if filtered.length === 0}
    <div class="empty">
      <Icon name="book-open" size={30} />
      <p>{books.length === 0 ? "Your library is empty." : query ? `Nothing matches “${query}”.` : "Nothing on this shelf yet."}</p>
      {#if books.length === 0}
        <button class="btn-ghost" onclick={onPickFolder} disabled={scanning}><Icon name="folder" size={15} /> Choose a folder of audiobooks</button>
      {/if}
    </div>
  {:else if layout === "grid"}
    <div class="grid">
      {#each filtered as book (book.book_id)}
        <BookCard {book} layout="grid" onOpen={onOpenBook} {onToggleFavorite} />
      {/each}
    </div>
  {:else}
    <div class="list">
      {#each filtered as book (book.book_id)}
        <BookCard {book} layout="list" onOpen={onOpenBook} {onToggleFavorite} />
      {/each}
    </div>
  {/if}
</div>

<style>
  .view { height: 100%; overflow-y: auto; padding: 24px 30px 20px; }
  .resume-bar {
    display: flex; align-items: center; gap: 14px;
    width: 100%;
    margin: -4px 0 18px;
    padding: 10px 14px 10px 10px;
    border-radius: var(--r-l);
    background: var(--raised);
    border: 1px solid var(--line);
    text-align: left;
    transition: border-color 0.2s ease, background 0.2s ease;
  }
  .resume-bar:hover { border-color: var(--line-2); background: var(--raised-hover); }
  .resume-cover {
    position: relative; flex: 0 0 52px; width: 52px; height: 78px;
    border-radius: var(--r-s); overflow: hidden;
    border: 1px solid var(--line-2);
    box-shadow: var(--shadow-1);
    font-size: 24px;
  }
  .resume-cover img { width: 100%; height: 100%; object-fit: cover; }
  .resume-cover .cover-fallback { position: absolute; inset: 0; display: grid; place-items: center; font-family: var(--serif); font-weight: 700; color: #e6e6e6; background: #161616; }
  .resume-cover .fb { display: none; }
  .resume-text { display: flex; flex-direction: column; gap: 2px; min-width: 0; flex: 1; }
  .resume-text strong { font-size: 13px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .resume-text small { font-size: 10.5px; color: var(--text-3); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; font-variant-numeric: tabular-nums; }
  .resume-track { flex: 1; min-width: 0; }
  .resume-cta { height: 34px; padding: 0 16px; font-size: 12px; flex: 0 0 auto; }
  @media (max-width: 900px) { .resume-track { display: none; } }
  .head { display: flex; align-items: flex-end; justify-content: space-between; gap: 20px; flex-wrap: wrap; }
  .head-title { display: flex; align-items: baseline; gap: 12px; }
  .head h1 { font-size: 30px; }
  .count { color: var(--text-3); font-size: 12px; font-variant-numeric: tabular-nums; }

  .head-controls { display: flex; align-items: center; gap: 10px; }
  .search {
    display: flex; align-items: center; gap: 8px;
    width: 300px; height: 36px; padding: 0 12px;
    border: 1px solid var(--line-2); border-radius: var(--r-pill);
    color: var(--text-3); background: var(--raised);
    transition: border-color 0.2s ease, box-shadow 0.2s ease;
  }
  .search:focus-within { border-color: var(--line-3); box-shadow: 0 0 0 3px var(--faint); }
  .search input { flex: 1; min-width: 0; background: none; border: 0; outline: none; color: var(--text); font-size: 12.5px; }
  .clear { color: var(--text-3); display: grid; place-items: center; }
  .clear:hover { color: var(--text); }

  .layout-toggle { display: flex; gap: 2px; padding: 3px; border: 1px solid var(--line-2); border-radius: var(--r-pill); }
  .layout-toggle button { width: 32px; height: 30px; border-radius: var(--r-pill); display: grid; place-items: center; color: var(--text-3); transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease; }
  .layout-toggle button:hover { color: var(--text); }
  .layout-toggle button.active { background: #ffffff; color: #111111; }

  .pills { display: flex; gap: 8px; margin: 18px 0 16px; }
  .pill {
    height: 30px; padding: 0 16px; border-radius: var(--r-pill);
    border: 1px solid var(--line-2);
    color: var(--text-2); font-size: 12px; font-weight: 600;
    transition: background 0.18s ease, color 0.18s ease, border-color 0.18s ease;
  }
  .pill:hover { color: var(--text); border-color: var(--line-3); }
  .pill.active { background: #ffffff; border-color: #ffffff; color: #111111; }

  .grid {
    display: grid;
    grid-template-columns: repeat(auto-fill, minmax(150px, 1fr));
    gap: 12px 6px;
  }
  .list { display: flex; flex-direction: column; gap: 2px; }

  .empty { display: flex; flex-direction: column; align-items: center; gap: 12px; padding: 70px 0; color: var(--text-3); }
  .empty p { font-size: 13px; }
</style>
