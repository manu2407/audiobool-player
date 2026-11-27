<script lang="ts">
  import Icon from "../Icon.svelte";
  import { formatTime, resolveCoverSrc, handleCoverError } from "../format";
  import type { BookSummary } from "../types";

  let {
    book,
    playing = false,
    positionMs = 0,
    durationMs = 0,
    onTogglePlay,
    onClose,
  }: {
    book: BookSummary;
    playing?: boolean;
    positionMs?: number;
    durationMs?: number;
    onTogglePlay: () => void;
    onClose: () => void;
  } = $props();

  const cover = $derived(resolveCoverSrc(book.cover_art_path));
  const progress = $derived(durationMs > 0 ? Math.min(100, (positionMs / durationMs) * 100) : 0);
</script>

<div class="stage">
  {#if cover}<img class="stage-bg" src={cover} alt="" aria-hidden="true" onerror={(e) => handleCoverError(e, book.cover_art_path)} />{/if}
  <div class="stage-veil" aria-hidden="true"></div>

  <button class="stage-close icon-btn" onclick={onClose} title="Back to the app (Esc)" aria-label="Close vinyl stage">
    <Icon name="close" size={20} />
  </button>

  <div class="turntable" class:spinning={playing} aria-hidden="true">
    <div class="vinyl">
      <div class="groove g1"></div><div class="groove g2"></div><div class="groove g3"></div>
      <div class="vlabel">
        {#if cover}
          <img src={cover} alt="" onerror={(e) => handleCoverError(e, book.cover_art_path)} />
        {:else}
          <span class="vlabel-fallback">{book.title.slice(0, 1).toUpperCase()}</span>
        {/if}
      </div>
    </div>
  </div>

  <div class="caption">
    <h1 class="display">{book.title}</h1>
    <p>{book.author ?? "Unknown author"}</p>
  </div>

  <button class="stage-play" onclick={onTogglePlay} title={playing ? "Pause" : "Play"} aria-label={playing ? "Pause" : "Play"}>
    <Icon name={playing ? "pause" : "play"} size={34} />
  </button>

  <div class="stage-times"><span>{formatTime(positionMs)}</span><div class="hairline-track stage-track"><div class="hairline-fill" style={`width: ${progress}%`}></div></div><span>{formatTime(durationMs)}</span></div>
</div>

<style>
  .stage { position: relative; height: 100%; overflow: hidden; display: flex; flex-direction: column; align-items: center; justify-content: center; gap: 4vh; background: var(--void); }
  .stage-bg { position: absolute; inset: -40px; width: calc(100% + 80px); height: calc(100% + 80px); object-fit: cover; filter: blur(60px) brightness(0.3) saturate(1.3); }
  .stage-veil { position: absolute; inset: 0; background: radial-gradient(/* taste-skill-ignore: scrim over cover art */ circle at 50% 42%, transparent 20%, rgba(0, 0, 0, 0.75) 78%); }

  .turntable, .caption, .stage-play, .stage-times { position: relative; z-index: 1; }

  .stage-close { position: absolute; top: 16px; right: 16px; background: rgba(10, 10, 10, 0.6); border: 1px solid var(--line-2); color: var(--text-2); z-index: 2; }

  .turntable { width: 240px; height: 240px; animation: spin 2.6s linear infinite; animation-play-state: paused; filter: drop-shadow(0 24px 60px rgba(0, 0, 0, 0.65)); }
  .turntable.spinning { animation-play-state: running; }
  @keyframes spin { from { transform: rotate(0); } to { transform: rotate(360deg); } }
  .vinyl {
    position: relative; width: 100%; height: 100%; border-radius: 50%;
    background: radial-gradient(/* taste-skill-ignore: scrim over cover art */ circle, #161616 58%, #101010 59%);
    border: 1px solid rgba(255, 255, 255, 0.06);
  }
  .groove { position: absolute; border-radius: 50%; border: 1px solid rgba(255, 255, 255, 0.05); }
  .g1 { inset: 14px; } .g2 { inset: 34px; } .g3 { inset: 54px; }
  .vlabel { position: absolute; inset: 32%; border-radius: 50%; overflow: hidden; border: 2px solid rgba(255, 255, 255, 0.12); }
  .vlabel img { width: 100%; height: 100%; object-fit: cover; }
  .vlabel-fallback { display: grid; place-items: center; width: 100%; height: 100%; font-family: var(--serif); font-size: 34px; color: #e6e6e6; background: #161616; }

  .caption { text-align: center; }
  .caption h1 { font-size: clamp(20px, 3.4vh, 30px); max-width: 640px; }
  .caption p { color: var(--text-2); margin-top: 6px; font-size: 13px; }

  .stage-play {
    width: 68px; height: 68px; border-radius: 50%;
    display: grid; place-items: center; color: #111111;
    background: #ffffff;
    transition: transform 0.15s ease;
  }
  .stage-play:hover { transform: scale(1.08); }

  .stage-times { display: flex; align-items: center; gap: 14px; width: min(480px, 80vw); font-size: 11px; color: var(--text-2); font-variant-numeric: tabular-nums; }
  .stage-track { flex: 1; }
</style>
