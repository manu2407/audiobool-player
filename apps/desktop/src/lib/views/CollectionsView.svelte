<script lang="ts">
  import Icon from "../Icon.svelte";
  import { resolveCoverSrc, handleCoverError } from "../format";
  import type { BookSummary, CustomCollection } from "../types";

  let {
    books = [],
    customCollections = [],
    onOpenShelf,
    onOpenCollection,
    onCreateCollection,
    onDeleteCollection,
  }: {
    books?: BookSummary[];
    customCollections?: CustomCollection[];
    onOpenShelf: (filter: "progress" | "favorites" | "completed" | "recent") => void;
    onOpenCollection: (collection: CustomCollection) => void;
    onCreateCollection: (name: string, bookIds: string[]) => void;
    onDeleteCollection: (id: string) => void;
  } = $props();

  const isComplete = (b: BookSummary) => b.duration_ms > 0 && (b.resume_position_ms ?? 0) >= b.duration_ms - 60_000;
  const isStarted = (b: BookSummary) => (b.resume_position_ms ?? 0) > 30_000;
  const coversFor = (list: BookSummary[]) => list.filter((b) => b.cover_art_path).slice(0, 4);

  const shelves = $derived([
    { id: "progress", label: "Currently Reading", icon: "book-open", books: books.filter((b) => isStarted(b) && !isComplete(b)) },
    { id: "favorites", label: "Favorites", icon: "heart", books: books.filter((b) => b.is_favorite) },
    { id: "completed", label: "Completed", icon: "check", books: books.filter(isComplete) },
    { id: "recent", label: "Recently Added", icon: "sparkles", books: [...books].sort((a, b) => b.added_at - a.added_at).slice(0, 24) },
  ] as const);

  let creating = $state(false);
  let newName = $state("");
  let picked = $state<Set<string>>(new Set());

  function togglePick(id: string) {
    const next = new Set(picked);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    picked = next;
  }

  function save() {
    const name = newName.trim();
    if (!name) return;
    onCreateCollection(name, [...picked]);
    creating = false;
    newName = "";
    picked = new Set();
  }
</script>

<div class="view">
  <header class="head">
    <div>
      <h1 class="display">Collections</h1>
      <p class="sub">Smart shelves built from your listening, plus your own groupings.</p>
    </div>
    <button class="btn-primary" onclick={() => (creating = true)}>
      <Icon name="plus" size={16} /> New collection
    </button>
  </header>

  <h3 class="overline section">Smart shelves</h3>
  <div class="grid">
    {#each shelves as shelf (shelf.id)}
      <button class="card lift" onclick={() => onOpenShelf(shelf.id)}>
        <span class="mosaic">
          {#each coversFor(shelf.books) as b (b.book_id)}
            <img src={resolveCoverSrc(b.cover_art_path)} alt="" loading="lazy" onerror={(e) => handleCoverError(e, b.cover_art_path)} />
          {/each}
          {#if shelf.books.length === 0}<span class="mosaic-empty"><Icon name={shelf.icon} size={30} /></span>{/if}
        </span>
        <span class="card-foot">
          <strong>{shelf.label}</strong>
          <small>{shelf.books.length} {shelf.books.length === 1 ? "book" : "books"}</small>
        </span>
      </button>
    {/each}
  </div>

  {#if customCollections.length > 0}
    <h3 class="overline section">Your collections</h3>
    <div class="grid">
      {#each customCollections as col (col.id)}
        {@const colBooks = books.filter((b) => col.bookIds.includes(b.book_id))}
        <div class="card custom lift">
          <button class="custom-open" onclick={() => onOpenCollection(col)} title={col.name}>
            <span class="mosaic">
              {#each coversFor(colBooks) as b (b.book_id)}
                <img src={resolveCoverSrc(b.cover_art_path)} alt="" loading="lazy" onerror={(e) => handleCoverError(e, b.cover_art_path)} />
              {/each}
              {#if colBooks.length === 0}<span class="mosaic-empty"><Icon name="star" size={30} /></span>{/if}
            </span>
            <span class="card-foot">
              <strong>{col.name}</strong>
              <small>{colBooks.length} {colBooks.length === 1 ? "book" : "books"}</small>
            </span>
          </button>
          <button class="icon-btn del" onclick={() => onDeleteCollection(col.id)} title="Delete collection" aria-label={`Delete ${col.name}`}>
            <Icon name="close" size={15} />
          </button>
        </div>
      {/each}
    </div>
  {/if}

  {#if creating}
    <div class="modal-backdrop" role="presentation" onclick={() => (creating = false)} onkeydown={() => {}}>
      <div class="modal zen-panel create" role="dialog" aria-label="New collection">
        <h2 class="display">New collection</h2>
        <input class="name-input" type="text" placeholder="Collection name…" bind:value={newName} aria-label="Collection name" />
        <div class="pick-list">
          {#each books as book (book.book_id)}
            <label class="pick-row">
              <input type="checkbox" checked={picked.has(book.book_id)} onchange={() => togglePick(book.book_id)} />
              <span class="pick-title">{book.title}</span>
            </label>
          {/each}
        </div>
        <div class="create-foot">
          <button class="btn-ghost" onclick={() => (creating = false)}>Cancel</button>
          <button class="btn-primary" onclick={save} disabled={!newName.trim()}>Create · {picked.size}</button>
        </div>
      </div>
    </div>
  {/if}
</div>

<style>
  .view { height: 100%; overflow-y: auto; padding: 24px 30px 20px; }
  .head { display: flex; align-items: flex-end; justify-content: space-between; gap: 16px; }
  .head h1 { font-size: 30px; }
  .sub { color: var(--text-2); font-size: 12px; margin-top: 4px; }
  .section { margin: 22px 0 10px; }

  .grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 12px; }
  .card { text-align: left; border-radius: var(--r-l); overflow: hidden; border: 1px solid var(--line-2); background: var(--panel); position: relative; }
  .custom { display: flex; }
  .custom-open { flex: 1; min-width: 0; text-align: left; }
  .del { position: absolute; top: 8px; right: 8px; opacity: 0.6; background: rgba(11, 9, 22, 0.5); }
  .del:hover { opacity: 1; color: var(--danger); }

  .mosaic { display: grid; grid-template-columns: repeat(2, 1fr); grid-auto-rows: 1fr; aspect-ratio: 2 / 1.35; background: var(--raised); }
  .mosaic img { width: 100%; height: 100%; object-fit: cover; border: 1px solid rgba(0, 0, 0, 0.25); }
  .mosaic-empty { grid-column: 1 / -1; display: grid; place-items: center; color: var(--text-3); }
  .card-foot { display: flex; align-items: center; justify-content: space-between; gap: 10px; padding: 12px 14px; }
  .card-foot strong { font-size: 13px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .card-foot small { color: var(--text-3); font-size: 10.5px; font-variant-numeric: tabular-nums; white-space: nowrap; }

  .create { width: min(520px, calc(100vw - 48px)); }
  .create h2 { font-size: 20px; margin-bottom: 12px; }
  .name-input { width: 100%; height: 38px; padding: 0 12px; border-radius: var(--r-s); border: 1px solid var(--line-2); background: var(--raised); color: var(--text); font-size: 13px; outline: none; }
  .name-input:focus { border-color: var(--line-3); box-shadow: 0 0 0 3px var(--faint); }
  .pick-list { max-height: 320px; overflow-y: auto; margin: 12px 0; display: flex; flex-direction: column; gap: 2px; }
  .pick-row { display: flex; align-items: center; gap: 10px; padding: 6px 8px; border-radius: var(--r-s); cursor: pointer; font-size: 12px; color: var(--text-2); }
  .pick-row:hover { background: var(--raised); }
  .pick-title { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
  .create-foot { display: flex; justify-content: flex-end; gap: 8px; }
</style>
