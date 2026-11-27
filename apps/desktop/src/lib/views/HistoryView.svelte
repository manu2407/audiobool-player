<script lang="ts">
  import Icon from "../Icon.svelte";
  import BookCard from "../components/BookCard.svelte";
  import type { BookSummary } from "../types";

  let {
    books = [],
    onOpenBook,
    onToggleFavorite,
  }: {
    books?: BookSummary[];
    onOpenBook: (book: BookSummary) => void;
    onToggleFavorite: (book: BookSummary) => void;
  } = $props();

  function dayLabel(ts: number | null): string {
    if (ts == null) return "Earlier";
    const d = new Date(ts);
    const now = new Date();
    const startOfToday = new Date(now.getFullYear(), now.getMonth(), now.getDate()).getTime();
    if (ts >= startOfToday) return "Today";
    if (ts >= startOfToday - 86400000) return "Yesterday";
    return d.toLocaleDateString([], { weekday: "short", month: "short", day: "numeric" });
  }

  const groups = $derived.by(() => {
    const played = [...books]
      .filter((b) => b.last_played_at != null)
      .sort((a, b) => (b.last_played_at ?? 0) - (a.last_played_at ?? 0));
    const map = new Map<string, BookSummary[]>();
    for (const b of played) {
      const label = dayLabel(b.last_played_at);
      const list = map.get(label) ?? [];
      list.push(b);
      map.set(label, list);
    }
    return [...map.entries()];
  });
</script>

<div class="view">
  <header class="head">
    <h1 class="display">History</h1>
    <p class="sub">Where you left off, day by day.</p>
  </header>

  {#if groups.length === 0}
    <div class="empty">
      <Icon name="history" size={30} />
      <p>Nothing played yet.<br />Press play on any book and it will appear here.</p>
    </div>
  {:else}
    {#each groups as [label, list] (label)}
      <h3 class="overline section">{label}</h3>
      <div class="list">
        {#each list as book (book.book_id)}
          <BookCard {book} layout="list" onOpen={onOpenBook} {onToggleFavorite} />
        {/each}
      </div>
    {/each}
  {/if}
</div>

<style>
  .view { height: 100%; overflow-y: auto; padding: 24px 30px 20px; }
  .head h1 { font-size: 30px; }
  .sub { color: var(--text-2); font-size: 12px; margin-top: 4px; }
  .section { margin: 22px 0 8px; }
  .list { display: flex; flex-direction: column; gap: 2px; max-width: 860px; }
  .empty { display: flex; flex-direction: column; align-items: center; gap: 12px; padding: 80px 0; color: var(--text-3); text-align: center; line-height: 1.7; }
</style>
