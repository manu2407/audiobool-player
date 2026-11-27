<script lang="ts">
  import Icon from "../Icon.svelte";
  import { formatTime, formatEta, resolveCoverSrc, handleCoverError } from "../format";
  import { DSP_ORDER, DSP_PROFILES, type DspPreset } from "../dsp";
  import type { BookDetail, BookSummary, SleepMode } from "../types";

  let {
    book,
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
    onCycleDsp,
    onCycleSleep,
    onToggleFavorite,
    onAddBookmark,
    onOpenZen,
  }: {
    book: BookSummary;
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
    onCycleDsp: () => void;
    onCycleSleep: () => void;
    onToggleFavorite: (book: BookSummary) => void;
    onAddBookmark: () => void;
    onOpenZen: () => void;
  } = $props();

  const cover = $derived(resolveCoverSrc(book.cover_art_path));
  const chapters = $derived(detail?.chapters ?? []);
  const currentChapterIndex = $derived.by(() => {
    let idx = 0;
    chapters.forEach((c, i) => {
      if (positionMs >= c.start_ms) idx = i;
    });
    return idx;
  });
  const currentChapter = $derived(chapters[currentChapterIndex] ?? null);
  const progressPct = $derived(durationMs > 0 ? Math.min(100, Math.max(0, (positionMs / durationMs) * 100)) : 0);
  const remainingMs = $derived(Math.max(0, durationMs - positionMs));
  const endsAt = $derived(durationMs > 0 ? formatEta(remainingMs, speed) : null);
  const sleepLabel = $derived.by(() => {
    if (sleep.kind === "minutes") return `Sleep · ${Math.max(1, Math.ceil(sleepLeftMs / 60000))}m`;
    if (sleep.kind === "chapter") return "Sleep · chapter end";
    return "Sleep";
  });

  // ---- scrubber ----
  let scrubbing = $state(false);
  let preview = $state<number | null>(null);
  const shown = $derived(preview ?? positionMs);
  const shownPct = $derived(durationMs > 0 ? Math.min(100, Math.max(0, (shown / durationMs) * 100)) : 0);
  const ratioOf = (e: PointerEvent) => {
    const r = (e.currentTarget as HTMLElement).getBoundingClientRect();
    return r.width > 0 ? Math.min(1, Math.max(0, (e.clientX - r.left) / r.width)) : 0;
  };
  function startScrub(e: PointerEvent) {
    if (durationMs <= 0) return;
    try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); } catch {}
    scrubbing = true;
    preview = Math.round(ratioOf(e) * durationMs);
  }
  const moveScrub = (e: PointerEvent) => { if (scrubbing) preview = Math.round(ratioOf(e) * durationMs); };
  function endScrub() {
    if (!scrubbing) return;
    scrubbing = false;
    if (preview !== null) onSeekAbsolute(preview);
    preview = null;
  }

  // ---- volume ----
  let volDrag = $state(false);
  function startVol(e: PointerEvent) {
    try { (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId); } catch {}
    volDrag = true;
    onSetVolume(Math.round(ratioOf(e) * 100) / 100);
  }
  const moveVol = (e: PointerEvent) => { if (volDrag) onSetVolume(Math.round(ratioOf(e) * 100) / 100); };
  const endVol = () => (volDrag = false);
</script>

<div class="view">
  {#if cover}<img class="backdrop" src={cover} alt="" aria-hidden="true" onerror={(e) => handleCoverError(e, book.cover_art_path)} />{/if}
  <div class="veil" aria-hidden="true"></div>

  <div class="layout">
    <div class="main">
      <div class="cover-col">
        <div class="cover">
          {#if cover}
            <img src={cover} alt="" onerror={(e) => handleCoverError(e, book.cover_art_path)} />
            <div class="cover-fallback fb" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
          {:else}
            <div class="cover-fallback" aria-hidden="true">{book.title.slice(0, 1).toUpperCase()}</div>
          {/if}
        </div>
        <button class="icon-btn zen-btn" onclick={onOpenZen} title="Zen mode (Z)" aria-label="Enter Zen mode">
          <Icon name="sparkles" size={17} />
        </button>
      </div>

      <div class="info-col">
        <span class="overline">Now playing</span>
        <h1 class="display np-title">{book.title}</h1>
        <p class="np-author">{book.author ?? "Unknown author"}{#if book.narrator} · read by {book.narrator}{/if}</p>
        {#if currentChapter}<p class="np-chapter">Chapter {currentChapterIndex + 1} — {currentChapter.title}</p>{/if}

        <div class="np-stats">
          <span>{Math.round(progressPct)}% complete</span>
          <span class="dot">·</span>
          <span>{formatTime(remainingMs)} left</span>
          {#if endsAt}<span class="dot">·</span><span>ends {endsAt}</span>{/if}
        </div>

        <div class="seek">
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
              <div class="track-fill" style={`width: ${shownPct}%`}></div>
              <div class="track-thumb" style={`left: ${shownPct}%`}></div>
            </div>
          </div>
          {#if chapters.length > 1 && durationMs > 0}
            <div class="ticks" aria-hidden="true">
              {#each chapters as ch (ch.chapter_id)}
                <span class="tick" class:passed={positionMs >= ch.end_ms} style={`left: ${(ch.start_ms / durationMs) * 100}%`}></span>
              {/each}
            </div>
          {/if}
          <div class="times"><span>{formatTime(positionMs)}</span><span>{formatTime(durationMs)}</span></div>
        </div>

        <div class="transport">
          <button class="round" onclick={() => onStepChapter(-1)} title="Previous chapter" aria-label="Previous chapter" disabled={chapters.length === 0}>
            <Icon name="skip-back" size={21} />
          </button>
          <button class="round" onclick={() => onSeekRelative(-15)} title="Back 15 seconds" aria-label="Rewind 15 seconds">
            <Icon name="rotate-ccw" size={21} />
          </button>
          <button class="play" onclick={onTogglePlay} title={playing ? "Pause (Space)" : "Play (Space)"} aria-label={playing ? "Pause" : "Play"}>
            <Icon name={playing ? "pause" : "play"} size={30} />
          </button>
          <button class="round" onclick={() => onSeekRelative(30)} title="Forward 30 seconds" aria-label="Forward 30 seconds">
            <Icon name="rotate-cw" size={21} />
          </button>
          <button class="round" onclick={() => onStepChapter(1)} title="Next chapter" aria-label="Next chapter" disabled={chapters.length === 0}>
            <Icon name="skip-forward" size={21} />
          </button>
        </div>

        <div class="tools">
          <button class="chip" onclick={onCycleSpeed} title="Playback speed — click to cycle">{speed.toFixed(speed % 1 === 0 ? 0 : 2).replace(/\.0+$|(\.\d*?)0+$/, "$1")}× speed</button>
          <button class="chip" onclick={onCycleDsp} title="DSP audio — click to cycle"><Icon name="sliders" size={12} />{DSP_PROFILES[dspPreset].shortLabel}</button>
          <button class="chip" class:chip-on={sleep.kind !== "off"} onclick={onCycleSleep} title="Sleep timer — click to cycle 15/30/45/60 min"><Icon name="moon" size={12} />{sleepLabel}</button>
          <button class="chip" onclick={onAddBookmark} title="Add bookmark at current position"><Icon name="bookmark" size={12} />Bookmark</button>
          <button class="chip" class:chip-on={book.is_favorite} onclick={() => onToggleFavorite(book)} title={book.is_favorite ? "Remove from favorites" : "Add to favorites"} aria-pressed={book.is_favorite}>
            <Icon name={book.is_favorite ? "heart-fill" : "heart"} size={12} />{book.is_favorite ? "Saved" : "Save"}
          </button>
        </div>

        <div class="volume">
          <button class="icon-btn" onclick={() => onSetVolume(volume > 0 ? 0 : 0.8)} title={volume > 0 ? "Mute" : "Unmute"} aria-label={volume > 0 ? "Mute" : "Unmute"}>
            <Icon name={volume === 0 ? "volume-mute" : "volume"} size={16} />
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
          <span class="vol-pct">{Math.round(volume * 100)}%</span>
        </div>
      </div>
    </div>

    {#if chapters.length > 0}
      <aside class="rail" aria-label="Chapter list">
        <span class="overline">Chapters · {chapters.length}</span>
        <div class="rail-list">
          {#each chapters as ch, i (ch.chapter_id)}
            {@const done = positionMs >= ch.end_ms}
            {@const current = i === currentChapterIndex}
            <button class="rail-row" class:current class:done onclick={() => onSeekAbsolute(ch.start_ms)} title={ch.title}>
              <span class="rail-num">{i + 1}</span>
              <span class="rail-title">{ch.title}</span>
              {#if current && playing}
                <span class="eq" aria-hidden="true"><span></span><span></span><span></span></span>
              {:else}
                <span class="rail-dur">{formatTime(Math.max(0, ch.end_ms - ch.start_ms))}</span>
              {/if}
            </button>
          {/each}
        </div>
      </aside>
    {/if}
  </div>
</div>

<style>
  .view { position: relative; height: 100%; overflow: hidden; background: var(--void); }
  .backdrop { position: absolute; inset: -40px; width: calc(100% + 80px); height: calc(100% + 80px); object-fit: cover; filter: blur(42px) saturate(1.15) brightness(0.32); }
  .veil { position: absolute; inset: 0; background: radial-gradient(/* taste-skill-ignore: scrim over cover art */ circle at 30% 40%, rgba(0, 0, 0, 0.25), rgba(0, 0, 0, 0.72) 75%); }

  .layout { position: relative; z-index: 1; height: 100%; display: grid; grid-template-columns: minmax(0, 1fr) 340px; gap: 20px; padding: 26px 26px 110px; overflow-y: auto; }

  .main { display: grid; grid-template-columns: auto minmax(0, 1fr); gap: 36px; align-items: center; align-content: center; }
  .cover-col { position: relative; }
  .cover { position: relative; width: 250px; aspect-ratio: 2 / 3; border-radius: var(--r-l); overflow: hidden; border: 1px solid rgba(255, 255, 255, 0.14); box-shadow: 0 24px 70px rgba(0, 0, 0, 0.6), 0 0 60px var(--faint); font-size: 64px; }
  .cover img { width: 100%; height: 100%; object-fit: cover; }
  .cover-fallback { position: absolute; inset: 0; display: grid; place-items: center; font-family: var(--serif); font-weight: 700; color: #e6e6e6; background: #161616; }
  .fb { display: none; }
  .zen-btn { position: absolute; right: -14px; bottom: -14px; background: var(--panel-solid); border: 1px solid var(--line-2); color: var(--accent-2); }

  .info-col { display: flex; flex-direction: column; gap: 8px; min-width: 0; }
  .np-title { font-size: clamp(22px, 3vh, 32px); }
  .np-author { color: var(--text-2); font-size: 13px; }
  .np-chapter { font-family: var(--serif); font-style: italic; font-size: 13.5px; color: #e3d9f5; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }

  .np-stats { display: flex; gap: 8px; font-size: 11.5px; color: var(--text-2); font-variant-numeric: tabular-nums; }
  .np-stats .dot { color: var(--text-3); }

  .seek { margin-top: 6px; }
  .track { height: 24px; display: flex; align-items: center; cursor: pointer; touch-action: none; }
  .track-bar { position: relative; width: 100%; height: 6px; border-radius: var(--r-pill); background: rgba(255, 255, 255, 0.14); }
  .track-fill { position: absolute; left: 0; top: 0; bottom: 0; border-radius: inherit; background: var(--accent); }
  .track-thumb { position: absolute; top: 50%; width: 13px; height: 13px; border-radius: 50%; background: #fff; transform: translate(-50%, -50%); box-shadow: 0 0 0 3px var(--accent-deep), 0 2px 8px rgba(0, 0, 0, 0.6); }
  .ticks { position: relative; height: 8px; margin-top: -2px; }
  .tick { position: absolute; top: 0; width: 2px; height: 8px; background: rgba(255, 255, 255, 0.3); border-radius: 1px; }
  .tick.passed { background: var(--accent-2); opacity: 0.6; }
  .times { display: flex; justify-content: space-between; font-size: 11px; color: var(--text-2); font-variant-numeric: tabular-nums; margin-top: 2px; }

  .transport { display: flex; align-items: center; gap: 14px; margin-top: 10px; }
  .round { width: 48px; height: 48px; border-radius: 50%; display: grid; place-items: center; color: var(--text-2); transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease; }
  .round:hover:not(:disabled) { color: #fff; background: rgba(255, 255, 255, 0.07); transform: scale(1.06); }
  .round:disabled { opacity: 0.3; }
  .play {
    width: 64px; height: 64px; border-radius: 50%;
    display: grid; place-items: center; color: #111;
    background: #ffffff;
    transition: transform 0.15s ease;
  }
  .play:hover { transform: scale(1.06); }

  .tools { display: flex; gap: 8px; margin-top: 14px; flex-wrap: wrap; }
  .chip { text-transform: capitalize; }

  .volume { display: flex; align-items: center; gap: 8px; margin-top: 12px; width: 220px; }
  .vol-track { flex: 1; height: 20px; display: flex; align-items: center; cursor: pointer; touch-action: none; }
  .vol-bar { width: 100%; height: 4px; border-radius: var(--r-pill); background: rgba(255, 255, 255, 0.14); overflow: hidden; }
  .vol-fill { height: 100%; background: #fff; }
  .vol-pct { font-size: 10.5px; color: var(--text-2); font-variant-numeric: tabular-nums; width: 32px; }

  .rail {
    min-height: 0; display: flex; flex-direction: column; gap: 10px;
    padding: 14px;
    border-radius: var(--r-l);
    background: rgba(10, 10, 10, 0.72);
    border: 1px solid var(--line-2);
  }
  .rail-list { flex: 1; overflow-y: auto; display: flex; flex-direction: column; gap: 2px; }
  .rail-row {
    display: grid; grid-template-columns: 26px minmax(0, 1fr) auto; gap: 8px; align-items: center;
    padding: 8px 10px; border-radius: var(--r-s); text-align: left;
    border: 1px solid transparent; transition: background 0.15s ease;
  }
  .rail-row:hover { background: rgba(255, 255, 255, 0.05); }
  .rail-row.current { background: rgba(255, 255, 255, 0.09); border-color: var(--line-3); }
  .rail-row.done .rail-title { color: var(--text-3); }
  .rail-num { font-size: 10.5px; color: var(--text-3); text-align: center; font-variant-numeric: tabular-nums; }
  .rail-row.current .rail-num { color: var(--accent-2); }
  .rail-title { font-size: 12px; white-space: nowrap; overflow: hidden; text-overflow: ellipsis; }
  .rail-dur { font-size: 10.5px; color: var(--text-3); font-variant-numeric: tabular-nums; }

  @media (max-width: 1080px) {
    .layout { grid-template-columns: 1fr; }
    .rail { display: none; }
  }
  @media (max-width: 760px) {
    .main { grid-template-columns: 1fr; gap: 18px; justify-items: center; text-align: center; }
    .cover { width: 170px; }
    .np-stats, .tools, .times { justify-content: center; }
    .seek, .volume { width: 100%; }
  }
</style>
