<script lang="ts">
  import Icon from "../Icon.svelte";
  import { formatTime, resolveCoverSrc, handleCoverError } from "../format";
  import { DSP_PROFILES, DSP_ORDER, type DspPreset } from "../dsp";
  import type { BookDetail, BookSummary, SleepMode } from "../types";

  let {
    book = null,
    detail = null,
    playing = false,
    positionMs = 0,
    durationMs = 0,
    speed = 1.0,
    volume = 1.0,
    dspPreset = "flat",
    sleep = { kind: "off" },
    sleepLeftMs = 0,
    onTogglePlay,
    onSeekRelative,
    onSeekAbsolute,
    onStepChapter,
    onCycleSpeed,
    onSetVolume,
    onToggleFavorite,
    onAddBookmark,
    onCycleDsp,
    onArmSleepMinutes,
    onArmSleepChapter,
    onClearSleep,
    onToggleChaptersDrawer,
    onOpenZen,
    onOpenPlayer,
  }: {
    book?: BookSummary | null;
    detail?: BookDetail | null;
    playing?: boolean;
    positionMs?: number;
    durationMs?: number;
    speed?: number;
    volume?: number;
    dspPreset?: DspPreset;
    sleep?: SleepMode;
    sleepLeftMs?: number;
    onTogglePlay: () => void;
    onSeekRelative: (sec: number) => void;
    onSeekAbsolute: (ms: number) => void;
    onStepChapter: (dir: 1 | -1) => void;
    onCycleSpeed: () => void;
    onSetVolume: (vol: number) => void;
    onToggleFavorite: (book: BookSummary) => void;
    onAddBookmark: () => void;
    onCycleDsp: () => void;
    onArmSleepMinutes: (minutes: number) => void;
    onArmSleepChapter: () => void;
    onClearSleep: () => void;
    onToggleChaptersDrawer: () => void;
    onOpenZen: () => void;
    onOpenPlayer: () => void;
  } = $props();

  const cover = $derived(resolveCoverSrc(book?.cover_art_path ?? null));
  const isPlaying = $derived(playing && !!book);
  const progress = $derived(durationMs > 0 ? Math.min(1, Math.max(0, positionMs / durationMs)) : 0);
  const chapters = $derived(detail?.chapters ?? []);
  const currentChapter = $derived.by(() => {
    let match: string | null = null;
    for (const ch of chapters) if (positionMs >= ch.start_ms) match = ch.title;
    return match;
  });
  const sleepLabel = $derived.by(() => {
    if (sleep.kind === "minutes") return `${Math.max(1, Math.ceil(sleepLeftMs / 60000))}m`;
    if (sleep.kind === "chapter") return "Ch end";
    return null;
  });

  // ---- scrubber ----
  let scrubbing = $state(false);
  let preview = $state<number | null>(null);
  const shown = $derived(preview ?? positionMs);
  const shownPct = $derived(durationMs > 0 ? Math.min(1, Math.max(0, shown / durationMs)) : 0);
  const trackRatio = (e: PointerEvent) => {
    const el = e.currentTarget as HTMLElement;
    const r = el.getBoundingClientRect();
    return r.width > 0 ? Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)) : 0;
  };
  function startScrub(e: PointerEvent) {
    if (durationMs <= 0) return;
    try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); } catch {}
    scrubbing = true;
    preview = Math.round(trackRatio(e) * durationMs);
  }
  const moveScrub = (e: PointerEvent) => { if (scrubbing) preview = Math.round(trackRatio(e) * durationMs); };
  function endScrub() {
    if (!scrubbing) return;
    scrubbing = false;
    if (preview !== null) onSeekAbsolute(preview);
    preview = null;
  }

  // ---- volume ----
  let volDrag = $state(false);
  const volRatio = (e: PointerEvent) => trackRatio(e);
  function startVol(e: PointerEvent) {
    try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); } catch {}
    volDrag = true;
    onSetVolume(Math.round(volRatio(e) * 100) / 100);
  }
  const moveVol = (e: PointerEvent) => { if (volDrag) onSetVolume(Math.round(volRatio(e) * 100) / 100); };
  const endVol = () => (volDrag = false);

  // ---- sleep popover ----
  let sleepPop = $state(false);
</script>

<footer class="player" aria-label="Playback controls">
  <!-- identity -->
  <button class="identity" onclick={onOpenPlayer} title="Open Now Playing">
    <span class="cover">
      {#if cover}
        <img src={cover} alt="" onerror={(e) => handleCoverError(e, book?.cover_art_path ?? null)} />
        <span class="cover-fallback fb" aria-hidden="true">{(book?.title ?? "?").slice(0, 1).toUpperCase()}</span>
      {:else}
        <span class="cover-fallback" aria-hidden="true">{book ? book.title.slice(0, 1).toUpperCase() : "?"}</span>
      {/if}
    </span>
    <span class="who">
      <strong>{book?.title ?? "Nothing playing"}</strong>
      <small>{currentChapter ?? book?.author ?? "Pick a book from your library"}</small>
    </span>
  </button>

  <!-- transport + progress -->
  <div class="mid">
    <div class="transport">
      <button class="speed-chip" onclick={onCycleSpeed} title="Playback speed" aria-label="Cycle playback speed">
        {speed.toFixed(speed % 1 === 0 ? 0 : 2).replace(/\.0+$|(\.\d*?)0+$/, "$1")}×
      </button>
      <button class="icon-btn sm" onclick={() => onSeekRelative(-15)} title="Back 15 seconds" aria-label="Rewind 15 seconds">
        <Icon name="rotate-ccw" size={19} />
      </button>
      <button class="play" onclick={onTogglePlay} title={isPlaying ? "Pause (Space)" : "Play (Space)"} aria-label={isPlaying ? "Pause" : "Play"}>
        <Icon name={isPlaying ? "pause" : "play"} size={22} />
      </button>
      <button class="icon-btn sm" onclick={() => onSeekRelative(30)} title="Forward 30 seconds" aria-label="Forward 30 seconds">
        <Icon name="rotate-cw" size={19} />
      </button>
      <button class="icon-btn sm" onclick={() => onStepChapter(1)} title="Next chapter" aria-label="Next chapter" disabled={chapters.length === 0}>
        <Icon name="skip-forward" size={18} />
      </button>
    </div>
    <div class="progress-row">
      {#if book}<span class="time">{formatTime(shown)}</span>{/if}
      <div
        class="track"
        role="slider"
        tabindex="0"
        aria-label="Playback position"
        aria-valuemin={0}
        aria-valuemax={Math.round(durationMs / 1000)}
        aria-valuenow={Math.round(shown / 1000)}
        aria-valuetext={`${formatTime(shown)} of ${formatTime(durationMs)}`}
        onpointerdown={startScrub}
        onpointermove={moveScrub}
        onpointerup={endScrub}
        onpointercancel={() => { scrubbing = false; preview = null; }}
      >
        <div class="track-bar">
          <div class="track-fill" style={`width: ${shownPct * 100}%`}></div>
          <div class="track-thumb" style={`left: ${shownPct * 100}%`}></div>
        </div>
      </div>
      {#if book}<span class="time">{formatTime(durationMs)}</span>{/if}
    </div>
  </div>

  <!-- right cluster -->
  <div class="right">
    <div class="volume">
      <button class="icon-btn sm" onclick={() => onSetVolume(volume > 0 ? 0 : 0.8)} title={volume > 0 ? "Mute" : "Unmute"} aria-label={volume > 0 ? "Mute" : "Unmute"}>
        <Icon name={volume === 0 ? "volume-mute" : "volume"} size={17} />
      </button>
      <div
        class="vol-track"
        role="slider"
        tabindex="0"
        aria-label="Volume"
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(volume * 100)}
        onpointerdown={startVol}
        onpointermove={moveVol}
        onpointerup={endVol}
        onpointercancel={endVol}
      >
        <div class="vol-bar"><div class="vol-fill" style={`width: ${volume * 100}%`}></div></div>
      </div>
    </div>

    <button class="chip dsp" onclick={onCycleDsp} title="DSP audio preset — click to cycle">
      <Icon name="sliders" size={12} /><span>{DSP_PROFILES[dspPreset].shortLabel}</span>
    </button>

    <div class="sleep-wrap">
      <button
        class="chip sleep"
        class:chip-on={sleep.kind !== "off"}
        onclick={() => (sleepPop = !sleepPop)}
        title="Sleep timer"
        aria-expanded={sleepPop}
      >
        <Icon name="moon" size={12} /><span>{sleepLabel ?? "Sleep"}</span>
      </button>
      {#if sleepPop}
        <div class="sleep-pop zen-panel" role="dialog" aria-label="Sleep timer">
          <div class="sleep-pop-row">
            {#each [15, 30, 45, 60] as m (m)}
              <button class="pop-pill" onclick={() => { onArmSleepMinutes(m); sleepPop = false; }}>{m}m</button>
            {/each}
          </div>
          <div class="sleep-pop-row">
            {#if sleep.kind === "off"}
              <button class="pop-pill wide" onclick={() => { onArmSleepChapter(); sleepPop = false; }}>End of chapter</button>
            {:else}
              <button class="pop-pill wide danger" onclick={() => { onClearSleep(); sleepPop = false; }}>Turn off{#if sleepLabel} ({sleepLabel}){/if}</button>
            {/if}
          </div>
        </div>
      {/if}
    </div>

    <button class="icon-btn" onclick={onToggleChaptersDrawer} title="Chapters & bookmarks" aria-label="Chapters and bookmarks">
      <Icon name="list-music" size={18} />
    </button>
    <button class="icon-btn" onclick={onOpenZen} title="Zen mode (Z)" aria-label="Enter Zen mode">
      <Icon name="sparkles" size={18} />
    </button>
    {#if book}
      <button class="icon-btn" class:is-accent={book.is_favorite} onclick={() => onToggleFavorite(book)} title={book.is_favorite ? "Remove from favorites" : "Add to favorites"} aria-pressed={book.is_favorite} aria-label={book.is_favorite ? "Remove from favorites" : "Add to favorites"}>
        <Icon name={book.is_favorite ? "heart-fill" : "heart"} size={18} />
      </button>
      <button class="icon-btn" onclick={onAddBookmark} title="Add bookmark at current position" aria-label="Add bookmark">
        <Icon name="bookmark" size={18} />
      </button>
    {/if}
  </div>
</footer>

<style>
  .player {
    position: absolute;
    left: calc(var(--sidebar-w) + 12px);
    right: 12px;
    bottom: 12px;
    height: var(--player-h);
    z-index: 40;
    display: grid;
    grid-template-columns: minmax(130px, 210px) minmax(0, 1fr) auto;
    align-items: center;
    gap: 14px;
    padding: 0 14px;
    border-radius: var(--r-l);
    background: var(--panel);
    border: 1px solid var(--line);
    box-shadow: var(--shadow-2), var(--hairline-top);
    transition: left 0.22s cubic-bezier(0.2, 0, 0, 1);
  }
  .identity { display: flex; align-items: center; gap: 10px; min-width: 0; text-align: left; border-radius: var(--r-m); padding: 4px; }
  .identity:hover { background: rgba(255, 255, 255, 0.05); }
  .cover {
    flex: 0 0 54px; width: 54px; height: 54px;
    border-radius: var(--r-s); overflow: hidden;
    border: 1px solid var(--line-2);
    box-shadow: var(--shadow-1);
    position: relative;
    font-size: 24px;
  }
  .cover img { width: 100%; height: 100%; object-fit: cover; }
  .cover-fallback { position: absolute; inset: 0; display: grid; place-items: center; font-family: var(--serif); font-weight: 700; color: #e6e6e6; background: #161616; }
  .fb { display: none; }
  .who { display: flex; flex-direction: column; gap: 2px; min-width: 0; }
  .who strong { font-family: var(--serif); font-size: 13.5px; line-height: 1.2; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .who small { font-size: 10.5px; color: var(--text-3); white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

  .mid { display: flex; align-items: center; gap: 16px; min-width: 0; height: 100%; }
  .transport { display: flex; align-items: center; gap: 4px; }
  .speed-chip {
    min-width: 40px; height: 26px; padding: 0 8px;
    border-radius: var(--r-pill);
    border: 1px solid var(--line-2);
    font-size: 11px; font-weight: 700; color: var(--text-2);
    font-variant-numeric: tabular-nums;
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .speed-chip:hover { color: #fff; background: #242424; }
  .icon-btn.sm { width: 32px; height: 32px; }
  .icon-btn:disabled { opacity: 0.35; cursor: default; }
  .play {
    width: 44px; height: 44px; border-radius: 50%;
    display: grid; place-items: center;
    color: #111;
    background: #ffffff;
    transition: transform 0.15s ease, filter 0.2s ease;
  }
  .play:hover { transform: scale(1.07); background: #e4e4e4; }

  .progress-row { flex: 1; display: flex; align-items: center; gap: 10px; min-width: 0; }
  .time { font-size: 10.5px; color: var(--text-3); font-variant-numeric: tabular-nums; white-space: nowrap; }
  .track { flex: 1; height: 22px; display: flex; align-items: center; cursor: pointer; min-width: 60px; touch-action: none; }
  .track-bar { position: relative; width: 100%; height: 5px; border-radius: var(--r-pill); background: rgba(255, 255, 255, 0.12); }
  .track-fill { position: absolute; left: 0; top: 0; bottom: 0; border-radius: inherit; background: var(--accent); }
  .track-thumb {
    position: absolute; top: 50%;
    width: 11px; height: 11px; border-radius: 50%;
    background: #ffffff;
    transform: translate(-50%, -50%);
    box-shadow: 0 0 0 2px rgba(109, 61, 240, 0.7), 0 2px 6px rgba(0, 0, 0, 0.5);
    pointer-events: none;
    transition: transform 0.12s ease;
  }
  .track:hover .track-thumb { transform: translate(-50%, -50%) scale(1.25); }

  .right { display: flex; align-items: center; gap: 6px; }
  .volume { display: flex; align-items: center; gap: 2px; }
  .vol-track { width: 74px; height: 22px; display: flex; align-items: center; cursor: pointer; touch-action: none; }
  .vol-bar { width: 100%; height: 4px; border-radius: var(--r-pill); background: rgba(255, 255, 255, 0.12); overflow: hidden; }
  .vol-fill { height: 100%; background: var(--accent-2); border-radius: inherit; }

  .dsp span { text-transform: capitalize; }
  .sleep-wrap { position: relative; }
  .sleep-pop {
    position: absolute; bottom: calc(100% + 12px); right: 0;
    padding: 10px; display: flex; flex-direction: column; gap: 8px;
    z-index: 50;
  }
  .sleep-pop-row { display: flex; gap: 6px; }
  .pop-pill {
    height: 28px; padding: 0 12px; border-radius: var(--r-pill);
    border: 1px solid var(--line-2); font-size: 11px; font-weight: 600; color: var(--text-2);
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .pop-pill:hover { color: var(--text); border-color: var(--line-3); background: var(--raised-hover); }
  .pop-pill.wide { flex: 1; }
  .pop-pill.danger { color: #ffb4ab; border-color: rgba(240, 101, 90, 0.4); }

  /* responsive ladder */
  @media (max-width: 1360px) { .vol-track { display: none; } .time { display: none; } }
  @media (max-width: 1240px) { .speed-chip { display: none; } .dsp { display: none; } }
  @media (max-width: 1120px) { .who { display: none; } .identity { padding: 0; } }
  @media (max-width: 900px) { .right .icon-btn[aria-label="Add bookmark"] { display: none; } }
</style>
