<script lang="ts">
  /**
   * ZenView — fullscreen listening takeover. Rendered INSTEAD of the app
   * shell (no titlebar, sidebar, topbar, or player bar). Real data only.
   */
  import { formatEta, formatTime, resolveCoverSrc, handleCoverError } from "../format";
  import type { BookDetail, BookSummary, Bookmark, SleepMode } from "../types";
  import { DSP_ORDER, DSP_PROFILES, type DspPreset } from "../dsp";
  import Icon from "../Icon.svelte";

  let {
    book,
    detail = null,
    playing = false,
    positionMs = 0,
    durationMs = 0,
    speed = 1.0,
    volume = 1.0,
    bookmarks = [],
    sleep = { kind: "off" },
    sleepLeftMs = 0,
    dspPreset = "flat",
    accent = "#f2b33d",
    onTogglePlay,
    onSeekRelative,
    onSeekAbsolute,
    onStepChapter,
    onCycleSpeed,
    onSetSpeed,
    onSetVolume,
    onToggleFavorite,
    onAddBookmark,
    onArmSleepMinutes,
    onArmSleepChapter,
    onClearSleep,
    onSetDspPreset,
    onExit,
  }: {
    book: BookSummary;
    detail?: BookDetail | null;
    playing?: boolean;
    positionMs?: number;
    durationMs?: number;
    speed?: number;
    volume?: number;
    bookmarks?: Bookmark[];
    sleep?: SleepMode;
    sleepLeftMs?: number;
    dspPreset?: DspPreset;
    accent?: string;
    onTogglePlay: () => void;
    onSeekRelative: (seconds: number) => void;
    onSeekAbsolute: (ms: number) => void;
    onStepChapter: (direction: 1 | -1) => void;
    onCycleSpeed: () => void;
    onSetSpeed?: (value: number) => void;
    onSetVolume?: (vol: number) => void;
    onToggleFavorite?: (book: BookSummary) => void;
    onAddBookmark?: (note: string) => void;
    onArmSleepMinutes?: (minutes: number) => void;
    onArmSleepChapter?: () => void;
    onClearSleep?: () => void;
    onSetDspPreset?: (preset: DspPreset) => void;
    onExit: () => void;
  } = $props();

  const coverSrc = $derived(resolveCoverSrc(book?.cover_art_path));

  // Shown position: live playback, or the drag preview while scrubbing.
  let scrubPreview = $state<number | null>(null);
  const shownPosition = $derived(scrubPreview ?? positionMs);

  const progressPercent = $derived.by(() => {
    if (durationMs <= 0) return 0;
    return Math.min(100, Math.max(0, (shownPosition / durationMs) * 100));
  });

  const chapters = $derived.by(() => {
    if (detail?.chapters && detail.chapters.length > 0) return detail.chapters;
    return [];
  });

  const currentChapterIndex = $derived.by(() => {
    let idx = 0;
    chapters.forEach((c, i) => {
      if (positionMs >= c.start_ms) idx = i;
    });
    return idx;
  });

  const currentChapter = $derived(chapters[currentChapterIndex] ?? null);

  const remainingMs = $derived(Math.max(0, durationMs - shownPosition));
  const endsAt = $derived(durationMs > 0 ? formatEta(remainingMs, speed) : null);

  // -- click + drag scrubbing (works everywhere, unlike native range) --
  let scrubbing = $state(false);

  function trackRatio(e: PointerEvent): number {
    const el = e.currentTarget as HTMLElement;
    const rect = el.getBoundingClientRect();
    if (rect.width <= 0) return 0;
    return Math.min(1, Math.max(0, (e.clientX - rect.left) / rect.width));
  }

  function startScrub(e: PointerEvent) {
    if (durationMs <= 0) return;
    try {
      (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    } catch {}
    scrubbing = true;
    scrubPreview = Math.round(trackRatio(e) * durationMs);
    poke();
  }

  function moveScrub(e: PointerEvent) {
    if (!scrubbing || durationMs <= 0) return;
    scrubPreview = Math.round(trackRatio(e) * durationMs);
    poke();
  }

  function endScrub() {
    if (!scrubbing) return;
    scrubbing = false;
    if (scrubPreview !== null) {
      onSeekAbsolute(scrubPreview);
      scrubPreview = null;
    }
    poke();
  }

  function cancelScrub() {
    scrubbing = false;
    scrubPreview = null;
  }

  // -- click + drag volume --
  let volDragging = $state(false);
  let volPreview = $state<number | null>(null);
  const shownVolume = $derived(volPreview ?? volume);

  function startVol(e: PointerEvent) {
    try {
      (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    } catch {}
    volDragging = true;
    volPreview = Math.round(trackRatio(e) * 100) / 100;
    poke();
  }

  function moveVol(e: PointerEvent) {
    if (!volDragging) return;
    volPreview = Math.round(trackRatio(e) * 100) / 100;
    poke();
  }

  function endVol() {
    if (!volDragging) return;
    volDragging = false;
    if (volPreview !== null) {
      onSetVolume?.(volPreview);
      volPreview = null;
    }
    poke();
  }

  function cancelVol() {
    volDragging = false;
    volPreview = null;
  }

  // -- cover-tinted ambience (whole mood follows the book) --
  function hexToRgba(hex: string, alpha: number): string {
    const h = hex.replace("#", "");
    const full = h.length === 3 ? h.split("").map((c) => c + c).join("") : h;
    const n = parseInt(full.slice(0, 6), 16);
    if (Number.isNaN(n)) return `rgba(242,179,61,${alpha})`;
    return `rgba(${(n >> 16) & 255},${(n >> 8) & 255},${n & 255},${alpha})`;
  }

  const accentGlow = $derived(hexToRgba(accent, 0.3));
  const accentFaint = $derived(hexToRgba(accent, 0.13));

  // Slow dust motes — fixed choreography, no layout cost.
  const DUST = [
    { x: 8, drift: 17, delay: 0, size: 3, peak: 72 },
    { x: 18, drift: 23, delay: 6, size: 2, peak: 60 },
    { x: 31, drift: 19, delay: 11, size: 4, peak: 78 },
    { x: 47, drift: 26, delay: 3, size: 2, peak: 66 },
    { x: 60, drift: 15, delay: 8, size: 3, peak: 74 },
    { x: 72, drift: 21, delay: 14, size: 2, peak: 62 },
    { x: 84, drift: 18, delay: 5, size: 3, peak: 70 },
    { x: 93, drift: 24, delay: 10, size: 2, peak: 64 },
  ];

  // Progress ring around the play button (r = 44 → C ≈ 276.5)
  const RING_C = 276.46;
  const ringOffset = $derived(RING_C * (1 - progressPercent / 100));

  function handleKeydown(e: KeyboardEvent) {
    if (e.key === "Escape") {
      e.preventDefault();
      if (pop !== null) {
        pop = null;
        poke();
      } else {
        onExit();
      }
    }
  }

  // -- direct-pick popups (tap the value you want, no cycling) --
  let pop = $state<null | "speed" | "sleep" | "audio" | "chapters">(null);

  const SPEED_STEPS = [0.75, 1.0, 1.25, 1.5, 1.75, 2.0, 2.5];

  function fmtSpeed(s: number): string {
    return `${Number.isInteger(s) ? s.toFixed(0) : s.toFixed(2).replace(/0$/, "")}×`;
  }

  function toggleSpeedPop() {
    if (!onSetSpeed) {
      onCycleSpeed();
      poke();
      return;
    }
    pop = pop === "speed" ? null : "speed";
    poke();
  }

  function pickSpeed(s: number) {
    onSetSpeed?.(s);
    flash(`${fmtSpeed(s)} speed`);
    pop = null;
    poke();
  }

  function toggleSleepPop() {
    pop = pop === "sleep" ? null : "sleep";
    poke();
  }

  function pickSleep(minutes: number) {
    onArmSleepMinutes?.(minutes);
    flash(`Sleep in ${minutes} min`);
    pop = null;
    poke();
  }

  function pickSleepChapter() {
    onArmSleepChapter?.();
    flash("Stops at chapter end");
    pop = null;
    poke();
  }

  function clearSleep() {
    onClearSleep?.();
    flash("Sleep timer off");
    pop = null;
    poke();
  }

  function toggleAudioPop() {
    pop = pop === "audio" ? null : "audio";
    poke();
  }

  function pickDsp(preset: DspPreset) {
    onSetDspPreset?.(preset);
    flash(DSP_PROFILES[preset].label);
    pop = null;
    poke();
  }

  // -- chapter sheet (see the list, jump straight in) --
  let chapterFilter = $state("");

  const filteredSheetChapters = $derived.by(() => {
    const q = chapterFilter.trim().toLowerCase();
    if (!q) return chapters;
    return chapters.filter(
      (c, i) =>
        c.title.toLowerCase().includes(q) || (i + 1).toString().includes(q)
    );
  });

  function openChapters() {
    chapterFilter = "";
    pop = "chapters";
    poke();
  }

  function jumpChapter(index: number, startMs: number, title: string) {
    onSeekAbsolute(startMs);
    flash(`Chapter ${index + 1} — ${title}`);
    pop = null;
    poke();
  }

  // -- idle fade: hide chrome + cursor after 4s of stillness while playing --
  let idle = $state(false);
  let idleTimer: number | null = null;

  function poke() {
    idle = false;
    if (idleTimer) {
      window.clearTimeout(idleTimer);
      idleTimer = null;
    }
    // Stay awake while a popup is open or audio is paused.
    if (playing && pop === null) {
      idleTimer = window.setTimeout(() => {
        idle = true;
        idleTimer = null;
      }, 4000);
    }
  }

  $effect(() => {
    // Re-arm whenever playback state flips or a popup opens/closes.
    // Paused never idles; an open popup never idles.
    void playing;
    void pop;
    poke();
    return () => {
      if (idleTimer) {
        window.clearTimeout(idleTimer);
        idleTimer = null;
      }
    };
  });

  // -- transient confirmation toast (bookmark / sleep actions) --
  let toast = $state<string | null>(null);
  let toastTimer: number | null = null;

  function flash(message: string) {
    toast = message;
    if (toastTimer) window.clearTimeout(toastTimer);
    toastTimer = window.setTimeout(() => {
      toast = null;
      toastTimer = null;
    }, 2200);
  }

  function addBookmarkHere() {
    onAddBookmark?.(`Bookmark at ${formatTime(positionMs)}`);
    flash(`Saved at ${formatTime(positionMs)}`);
    poke();
  }

  // -- sleep timer label (live countdown while armed) --
  const sleepLabel = $derived.by(() => {
    if (sleep.kind === "minutes") {
      const mins = Math.max(1, Math.ceil(sleepLeftMs / 60000));
      return `${mins}m`;
    }
    if (sleep.kind === "chapter") return "Ch end";
    return "Off";
  });

  // -- volume mute toggle + elapsed/remaining flip --
  let lastVolume = $state(1);

  function toggleMute() {
    if (volume > 0) {
      lastVolume = volume;
      onSetVolume?.(0);
    } else {
      onSetVolume?.(lastVolume || 0.8);
    }
    poke();
  }

  let showRemaining = $state(true);
</script>

<svelte:window onkeydown={handleKeydown} />

<!-- svelte-ignore a11y_no_static_element_interactions -->
<div
  class="zen-app"
  class:is-playing={playing}
  class:idle
  style={`--zen-accent: ${accent}; --zen-glow: ${accentGlow}; --zen-faint: ${accentFaint};`}
  onmousemove={poke}
>
  {#if coverSrc}
    <div class="zen-bg" style={`background-image: url('${coverSrc}');`} aria-hidden="true"></div>
  {:else}
    <div class="zen-bg zen-bg-empty" aria-hidden="true"></div>
  {/if}
  <div class="zen-aurora" aria-hidden="true">
    <span class="orb orb-a"></span>
    <span class="orb orb-b"></span>
    <span class="orb orb-c"></span>
  </div>
  <div class="zen-scrim" aria-hidden="true"></div>
  <div class="zen-dust" aria-hidden="true">
    {#each DUST as d (d.x)}
      <span
        style={`left: ${d.x}%; width: ${d.size}px; height: ${d.size}px; animation-duration: ${d.drift}s; animation-delay: ${d.delay}s; --peak: ${d.peak}vh;`}
      ></span>
    {/each}
  </div>

  <header class="zen-topbar">
    <button
      class="zen-icon-btn"
      onclick={onExit}
      aria-label="Exit Zen mode"
      title="Exit Zen mode (Esc)"
    >
      <Icon name="close" size={22} />
    </button>
    <div class="zen-top-divider" aria-hidden="true"></div>
    <span class="zen-mode-label">Zen</span>
    {#if playing}
      <span class="zen-live-pill" title="Audio playing">
        <span class="zen-live-dot" aria-hidden="true"></span> Playing
      </span>
    {:else}
      <span class="zen-paused-pill">Paused</span>
    {/if}
    <div class="zen-top-actions">
      {#if onToggleFavorite}
        <button
          class="zen-icon-btn"
          class:is-fav={book.is_favorite}
          onclick={() => onToggleFavorite?.(book)}
          aria-label={book.is_favorite ? "Remove from favorites" : "Add to favorites"}
          title={book.is_favorite ? "Remove from favorites" : "Add to favorites (F)"}
        >
          <Icon name={book.is_favorite ? "heart-fill" : "heart"} size={20} />
        </button>
      {/if}
      <button
        class="zen-icon-btn"
        onclick={addBookmarkHere}
        aria-label="Add bookmark at current position"
        title="Add bookmark (B)"
      >
        <Icon name="bookmark" size={20} />
      </button>
    </div>
  </header>

  <main class="zen-center">
    <div class="zen-cover-wrap">
      <button
        class="zen-cover-btn"
        onclick={() => {
          onTogglePlay();
          poke();
        }}
        aria-label={playing ? "Pause" : "Play"}
        title={playing ? "Pause (Space)" : "Play (Space)"}
      >
        {#if coverSrc}
          <img
            src={coverSrc}
            alt=""
            class="zen-cover"
            onerror={(e) => handleCoverError(e, book.cover_art_path)}
          />
        {:else}
          <div class="zen-cover zen-cover-fallback" aria-hidden="true">
            {book.title.slice(0, 1).toUpperCase()}
          </div>
        {/if}
      </button>
    </div>

    <h1 class="zen-title">{book.title}</h1>
    <div class="zen-author">{book.author || "Unknown author"}</div>
    {#if currentChapter}
      <button
        class="zen-chapter zen-chapter-btn"
        onclick={openChapters}
        title="Show chapter list"
        aria-label={`Show chapter list, currently chapter ${currentChapterIndex + 1} of ${chapters.length}`}
        aria-expanded={pop === "chapters"}
      >
        <span>{`Chapter ${currentChapterIndex + 1}${chapters.length ? ` of ${chapters.length}` : ""} — ${currentChapter.title}`}</span>
        <Icon name="chevron-down" size={14} />
      </button>
    {:else if book.genre}
      <div class="zen-chapter">{book.genre}</div>
    {/if}

    <div class="zen-stats" aria-live="off">
      <span>{Math.round(progressPercent)}% complete</span>
      <span class="zen-stat-dot" aria-hidden="true">•</span>
      <span>{formatTime(remainingMs)} left</span>
      {#if endsAt}
        <span class="zen-stat-dot" aria-hidden="true">•</span>
        <span>ends {endsAt}</span>
      {/if}
    </div>

    <div class="zen-seek">
      <!-- svelte-ignore a11y_no_static_element_interactions -->
      <div
        class="zen-track"
        role="slider"
        tabindex="0"
        aria-label="Playback position. Activate then use arrow keys, or click and drag to seek."
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={Math.round(progressPercent)}
        aria-valuetext={`${formatTime(shownPosition)} of ${formatTime(durationMs)}`}
        onpointerdown={startScrub}
        onpointermove={moveScrub}
        onpointerup={endScrub}
        onpointercancel={cancelScrub}
        title="Click or drag to seek"
      >
        <div class="zen-track-bar">
          <div class="zen-track-fill" style={`width: ${progressPercent}%`}></div>
          <div class="zen-track-thumb" style={`left: ${progressPercent}%`}></div>
        </div>
      </div>
      {#if chapters.length > 1 && durationMs > 0}
        <div class="zen-chapters" role="group" aria-label="Jump to chapter">
          {#each chapters as ch, i (ch.chapter_id)}
            {@const segW = Math.max(1.5, ((Math.max(0, ch.end_ms - ch.start_ms)) / durationMs) * 100)}
            <button
              class="zen-seg"
              class:done={shownPosition >= ch.end_ms}
              class:now={shownPosition >= ch.start_ms && shownPosition < ch.end_ms}
              style={`width: ${segW}%`}
              onclick={() => {
                onSeekAbsolute(ch.start_ms);
                flash(`Chapter ${i + 1} — ${ch.title}`);
                poke();
              }}
              title={`${i + 1}. ${ch.title}`}
              aria-label={`Jump to chapter ${i + 1}: ${ch.title}`}
            ><span></span></button>
          {/each}
        </div>
      {/if}
      <div class="zen-times">
        <span>{formatTime(positionMs)}</span>
        <button
          class="zen-time-flip"
          onclick={() => {
            showRemaining = !showRemaining;
            poke();
          }}
          title="Toggle elapsed / remaining"
          aria-label="Toggle elapsed or remaining time"
        >
          {showRemaining ? `-${formatTime(remainingMs)}` : formatTime(durationMs)}
        </button>
      </div>
    </div>

    <div class="zen-transport">
      <button
        class="zen-round"
        onclick={() => onStepChapter(-1)}
        title="Previous chapter"
        aria-label="Previous chapter"
        disabled={chapters.length === 0}
      >
        <Icon name="skip-back" size={24} />
      </button>
      <button
        class="zen-round"
        onclick={() => onSeekRelative(-15)}
        title="Rewind 15 seconds"
        aria-label="Rewind 15 seconds"
      >
        <Icon name="rotate-ccw" size={24} />
        <small>15</small>
      </button>

      <div class="zen-play-wrap">
        <svg class="zen-ring" viewBox="0 0 96 96" aria-hidden="true">
          <defs>
            <linearGradient id="zenRingGrad" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" stop-color="var(--zen-accent)" />
              <stop offset="1" stop-color="var(--zen-accent)" />
            </linearGradient>
          </defs>
          <circle cx="48" cy="48" r="44" class="zen-ring-track" />
          <circle
            cx="48"
            cy="48"
            r="44"
            class="zen-ring-fill"
            stroke="url(#zenRingGrad)"
            stroke-dasharray={RING_C}
            stroke-dashoffset={ringOffset}
          />
        </svg>
        <button
          class="zen-play"
          onclick={onTogglePlay}
          title={playing ? "Pause (Space)" : "Play (Space)"}
          aria-label={playing ? "Pause" : "Play"}
        >
          {#if playing}
            <Icon name="pause" size={34} />
          {:else}
            <Icon name="play" size={34} />
          {/if}
        </button>
      </div>

      <button
        class="zen-round"
        onclick={() => onSeekRelative(30)}
        title="Forward 30 seconds"
        aria-label="Forward 30 seconds"
      >
        <Icon name="rotate-cw" size={24} />
        <small>30</small>
      </button>
      <button
        class="zen-round"
        onclick={() => onStepChapter(1)}
        title="Next chapter"
        aria-label="Next chapter"
        disabled={chapters.length === 0}
      >
        <Icon name="skip-forward" size={24} />
      </button>
    </div>

    <div class="zen-tools-wrap">
      {#if pop === "speed"}
        <div class="zen-pop" role="dialog" aria-label="Choose playback speed">
          <div class="zen-pop-pills">
            {#each SPEED_STEPS as s (s)}
              <button
                class="zen-pill"
                class:on={Math.abs(speed - s) < 0.01}
                onclick={() => pickSpeed(s)}
                aria-pressed={Math.abs(speed - s) < 0.01}
              >
                {fmtSpeed(s)}
              </button>
            {/each}
          </div>
        </div>
      {:else if pop === "sleep"}
        <div class="zen-pop" role="dialog" aria-label="Set sleep timer">
          {#if sleep.kind === "minutes"}
            <div class="zen-pop-line">Stops in <strong>{sleepLabel}</strong></div>
          {:else if sleep.kind === "chapter"}
            <div class="zen-pop-line">Stops at <strong>chapter end</strong></div>
          {/if}
          <div class="zen-pop-pills">
            {#each [15, 30, 45, 60] as m (m)}
              <button class="zen-pill" onclick={() => pickSleep(m)}>{m}m</button>
            {/each}
            {#if sleep.kind === "off"}
              <button class="zen-pill zen-pill-wide" onclick={pickSleepChapter}>Chapter end</button>
            {:else}
              <button class="zen-pill zen-pill-danger" onclick={clearSleep}>Off</button>
            {/if}
          </div>
        </div>
      {/if}

      {#if pop === "audio"}
        <div class="zen-pop" role="dialog" aria-label="Audio settings">
          <div class="zen-pop-volrow">
            <button
              class="zen-mute-btn"
              onclick={toggleMute}
              aria-label={volume === 0 ? "Unmute" : "Mute"}
              title={volume === 0 ? "Unmute (M)" : "Mute (M)"}
            >
              <Icon name={volume === 0 ? "volume-mute" : "volume"} size={22} />
            </button>
            <!-- svelte-ignore a11y_no_static_element_interactions -->
            <div
              class="zen-vol-track zen-vol-track-big"
              role="slider"
              tabindex="0"
              aria-label="Volume. Click and drag to change."
              aria-valuemin={0}
              aria-valuemax={100}
              aria-valuenow={Math.round(shownVolume * 100)}
              onpointerdown={startVol}
              onpointermove={moveVol}
              onpointerup={endVol}
              onpointercancel={cancelVol}
              title="Click or drag to set volume"
            >
              <div class="zen-vol-bar">
                <div class="zen-vol-fill" style={`width: ${shownVolume * 100}%`}></div>
                <div class="zen-vol-thumb" style={`left: ${shownVolume * 100}%`}></div>
              </div>
            </div>
            <span class="zen-pop-volpct">{Math.round(shownVolume * 100)}%</span>
          </div>
          <div class="zen-pop-pills">
            {#each DSP_ORDER as preset (preset)}
              <button
                class="zen-pill"
                class:on={dspPreset === preset}
                onclick={() => pickDsp(preset)}
                title={DSP_PROFILES[preset].description}
                aria-pressed={dspPreset === preset}
              >
                {DSP_PROFILES[preset].shortLabel}
              </button>
            {/each}
          </div>
        </div>
      {/if}

      <div class="zen-tools">
      <button
        class="zen-tool"
        onclick={toggleSpeedPop}
        title="Choose playback speed"
        aria-label={`Playback speed ${fmtSpeed(speed)} — activate to change`}
        aria-expanded={pop === "speed"}
      >
        <div class="zen-tool-value">{fmtSpeed(speed)}</div>
        <div class="zen-tool-label">Speed</div>
      </button>

      {#if onSetVolume}
        <button
          class="zen-tool"
          onclick={toggleAudioPop}
          title="Volume and sound"
          aria-label={`Audio settings, volume ${Math.round(volume * 100)} percent — activate to change`}
          aria-expanded={pop === "audio"}
        >
          <div class="zen-tool-icon"><Icon name={volume === 0 ? "volume-mute" : "volume"} size={22} /></div>
          <div class="zen-tool-label">Audio</div>
        </button>
      {/if}

      <button
        class="zen-tool"
        class:sleep-on={sleep.kind !== "off"}
        onclick={toggleSleepPop}
        title="Set sleep timer"
        aria-label={sleep.kind !== "off" ? `Sleep timer ${sleepLabel} — activate to change` : "Set sleep timer"}
        aria-expanded={pop === "sleep"}
      >
        <div class="zen-tool-value">{sleepLabel}</div>
        <div class="zen-tool-label">Sleep</div>
      </button>

      <button
        class="zen-tool"
        onclick={addBookmarkHere}
        title="Add bookmark"
        aria-label={bookmarks.length > 0 ? `Add bookmark (${bookmarks.length} saved)` : "Add bookmark"}
      >
        <div class="zen-tool-icon"><Icon name="bookmark" size={22} /></div>
        <div class="zen-tool-label">Bookmark{#if bookmarks.length} ({bookmarks.length}){/if}</div>
      </button>

      <button class="zen-tool" onclick={onExit} title="Back to the library" aria-label="Exit Zen mode">
        <div class="zen-tool-icon"><Icon name="list" size={22} /></div>
        <div class="zen-tool-label">Library</div>
      </button>
      </div><!-- /.zen-tools -->
    </div><!-- /.zen-tools-wrap -->

    <p class="zen-hint" aria-hidden="true">Z / Esc to exit · Space to play · Chrome fades when idle</p>

    {#if pop === "chapters"}
      <div class="zen-sheet-wrap">
        <div class="zen-sheet" role="dialog" aria-label="Chapter list">
          <div class="zen-sheet-head">
            <strong>Chapters ({chapters.length})</strong>
            <button
              class="zen-icon-btn"
              onclick={() => {
                pop = null;
                poke();
              }}
              aria-label="Close chapter list"
              title="Close (Esc)"
            >
              <Icon name="close" size={18} />
            </button>
          </div>
          {#if chapters.length > 6}
            <div class="zen-sheet-search">
              <Icon name="search" size={14} />
              <input
                type="search"
                placeholder="Filter chapters…"
                bind:value={chapterFilter}
                aria-label="Filter chapters"
              />
              {#if chapterFilter}
                <button
                  class="zen-sheet-clear"
                  onclick={() => (chapterFilter = "")}
                  aria-label="Clear filter"
                >
                  <Icon name="close" size={12} />
                </button>
              {/if}
            </div>
          {/if}
          <div class="zen-sheet-list">
            {#if filteredSheetChapters.length === 0}
              <div class="zen-sheet-empty">No chapters match "{chapterFilter}".</div>
            {:else}
              {#each filteredSheetChapters as ch (ch.chapter_id)}
                {@const origIdx = chapters.findIndex((c) => c.chapter_id === ch.chapter_id)}
                {@const isCurrent = origIdx === currentChapterIndex}
                <button
                  class="zen-sheet-row"
                  class:current={isCurrent}
                  onclick={() => jumpChapter(origIdx, ch.start_ms, ch.title)}
                  title={`Jump to ${ch.title}`}
                >
                  <span class="zen-sheet-num">{origIdx + 1}</span>
                  <span class="zen-sheet-title">{ch.title}</span>
                  <span class="zen-sheet-dur">{formatTime(Math.max(0, ch.end_ms - ch.start_ms))}</span>
                  {#if isCurrent && playing}
                    <span class="zen-sheet-eq" aria-hidden="true"><span></span><span></span><span></span></span>
                  {/if}
                </button>
              {/each}
            {/if}
          </div>
        </div>
      </div>
    {/if}

    {#if toast}
      <div class="zen-toast" role="status">{toast}</div>
    {/if}
  </main>
  <div class="zen-vignette" aria-hidden="true"></div>
  <div class="zen-grain" aria-hidden="true"></div>
</div>

<style>
  .zen-app {
    position: relative;
    width: 100%;
    height: 100vh;
    height: 100dvh;
    isolation: isolate;
    background: #000000;
    color: #ffffff;
    overflow: hidden;
    display: flex;
    flex-direction: column;
    user-select: none;
  }

  .zen-bg {
    position: absolute;
    inset: -4%;
    background-position: center;
    background-size: cover;
    filter: blur(46px) saturate(1.1) brightness(0.55);
    transform: scale(1.1);
    z-index: -3;
    transition: filter 0.6s ease;
  }

  .zen-bg-empty {
    background: #101010;
  }

  .zen-app.is-playing .zen-bg {
    filter: blur(52px) saturate(1.35) brightness(0.62);
  }

  .zen-scrim {
    position: absolute;
    inset: 0;
    background: radial-gradient(circle at 50% 30%, rgba(242, 179, 61, 0.1), rgba(0, 0, 0, 0.55) 58%, rgba(0, 0, 0, 0.9)), /* taste-skill-ignore: scrim over cover art */
      linear-gradient(180deg, rgba(0, 0, 0, 0.3), rgba(0, 0, 0, 0.55)); /* taste-skill-ignore: scrim over cover art */
    z-index: -1;
  }

  /* Drifting aurora light, tinted by the book's cover */
  .zen-aurora {
    position: absolute;
    inset: 0;
    overflow: hidden;
    z-index: -2;
    pointer-events: none;
  }

  .orb {
    position: absolute;
    width: 46vmax;
    height: 46vmax;
    border-radius: 50%;
    filter: blur(70px);
    opacity: 0.55;
    will-change: transform;
  }

  .orb-a {
    background: radial-gradient(circle, var(--zen-glow), transparent 65%); /* taste-skill-ignore: cover-hue ambience */
    top: -14%;
    left: -12%;
    animation: driftA 26s ease-in-out infinite alternate;
  }

  .orb-b {
    background: radial-gradient(circle, var(--zen-faint), transparent 65%); /* taste-skill-ignore: cover-hue ambience */
    top: 8%;
    right: -16%;
    animation: driftB 34s ease-in-out infinite alternate;
  }

  .orb-c {
    background: radial-gradient(circle, rgba(242, 179, 61, 0.22), transparent 65%); /* taste-skill-ignore: cover-hue ambience */
    bottom: -18%;
    left: 30%;
    animation: driftC 40s ease-in-out infinite alternate;
  }

  @keyframes driftA {
    to { transform: translate(9vw, 7vh) scale(1.15); }
  }

  @keyframes driftB {
    to { transform: translate(-8vw, 9vh) scale(0.88); }
  }

  @keyframes driftC {
    to { transform: translate(-6vw, -6vh) scale(1.12); }
  }

  /* Rising dust motes */
  .zen-dust {
    position: absolute;
    inset: 0;
    overflow: hidden;
    z-index: 4;
    pointer-events: none;
  }

  .zen-dust span {
    position: absolute;
    bottom: -12px;
    border-radius: 50%;
    background: rgba(255, 255, 255, 0.55);
    box-shadow: 0 0 6px var(--zen-glow);
    opacity: 0;
    animation: dustRise linear infinite;
    will-change: transform, opacity;
  }

  @keyframes dustRise {
    0% {
      transform: translateY(0);
      opacity: 0;
    }
    12% {
      opacity: 0.55;
    }
    82% {
      opacity: 0.35;
    }
    100% {
      transform: translateY(calc(var(--peak) * -1));
      opacity: 0;
    }
  }

  /* Cinematic vignette + grain over everything */
  .zen-vignette {
    position: absolute;
    inset: 0;
    z-index: 40;
    pointer-events: none;
    background: radial-gradient(ellipse at center, transparent 52%, rgba(2, 2, 6, 0.42) 100%); /* taste-skill-ignore: scrim over cover art */
  }

  .zen-grain {
    position: absolute;
    inset: 0;
    z-index: 41;
    pointer-events: none;
    opacity: 0.05;
    background-image: url("data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='140' height='140'%3E%3Cfilter id='n'%3E%3CfeTurbulence type='fractalNoise' baseFrequency='0.9' numOctaves='2'/%3E%3C/filter%3E%3Crect width='140' height='140' filter='url(%23n)'/%3E%3C/svg%3E");
  }

  .zen-topbar {
    flex: 0 0 auto;
    min-height: 60px;
    display: flex;
    align-items: center;
    gap: 4px;
    padding: 8px 28px;
    color: #d9d9d9;
    font-size: 14px;
    z-index: 5;
    background: linear-gradient(180deg, rgba(0, 0, 0, 0.75), transparent); /* taste-skill-ignore: scrim over cover art */
  }

  .zen-icon-btn {
    border: 0;
    background: transparent;
    padding: 8px;
    cursor: pointer;
    color: inherit;
    opacity: 0.85;
    transition: opacity 0.2s;
    display: grid;
    place-items: center;
    border-radius: 8px;
  }

  .zen-icon-btn:hover {
    opacity: 1;
    background: rgba(255, 255, 255, 0.07);
  }

  .zen-icon-btn.is-fav {
    color: #ff7a7a;
    opacity: 1;
  }

  .zen-top-divider {
    height: 22px;
    width: 1px;
    background: rgba(255, 255, 255, 0.14);
    margin: 0 14px;
  }

  .zen-mode-label {
    font-weight: 600;
    letter-spacing: 0.06em;
    text-transform: uppercase;
    font-size: 12px;
    color: #b4b4b4;
  }

  .zen-live-pill,
  .zen-paused-pill {
    display: inline-flex;
    align-items: center;
    gap: 6px;
    margin-left: 12px;
    padding: 3px 10px;
    border-radius: 999px;
    font-size: 11px;
    font-weight: 700;
    letter-spacing: 0.05em;
  }

  .zen-live-pill {
    background: rgba(74, 222, 128, 0.12);
    border: 1px solid rgba(74, 222, 128, 0.3);
    color: #c6f24e;
  }

  .zen-live-dot {
    width: 6px;
    height: 6px;
    border-radius: 50%;
    background: #c6f24e;
    box-shadow: 0 0 8px #c6f24e;
    animation: zenBlink 1.6s ease-in-out infinite;
  }

  @keyframes zenBlink {
    50% { opacity: 0.35; }
  }

  .zen-paused-pill {
    background: rgba(255, 255, 255, 0.06);
    border: 1px solid rgba(255, 255, 255, 0.12);
    color: #949494;
  }

  .zen-top-actions {
    margin-left: auto;
    display: flex;
    align-items: center;
    gap: 2px;
  }

  .zen-center {
    flex: 1;
    min-height: 0;
    width: min(560px, 92vw);
    margin: 0 auto;
    padding: 4px 0 20px;
    text-align: center;
    z-index: 5;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
  }

  /* Gentle staggered entrance */
  .zen-center > * {
    animation: zenRise 0.55s cubic-bezier(0.16, 1, 0.3, 1) both;
  }

  .zen-center > *:nth-child(2) { animation-delay: 0.05s; }
  .zen-center > *:nth-child(3) { animation-delay: 0.1s; }
  .zen-center > *:nth-child(4) { animation-delay: 0.15s; }
  .zen-center > *:nth-child(5) { animation-delay: 0.2s; }
  .zen-center > *:nth-child(6) { animation-delay: 0.25s; }
  .zen-center > *:nth-child(7) { animation-delay: 0.3s; }
  .zen-center > *:nth-child(8) { animation-delay: 0.35s; }

  @keyframes zenRise {
    from {
      opacity: 0;
      transform: translateY(14px);
    }
    to {
      opacity: 1;
      transform: translateY(0);
    }
  }

  /* Idle: melt the chrome away, keep story + transport */
  .zen-app.idle {
    cursor: none;
  }

  .zen-topbar,
  .zen-stats,
  .zen-tools,
  .zen-hint {
    transition: opacity 0.7s ease;
  }

  .zen-app.idle .zen-topbar,
  .zen-app.idle .zen-stats,
  .zen-app.idle .zen-tools,
  .zen-app.idle .zen-hint {
    opacity: 0;
    pointer-events: none;
  }

  .zen-cover-wrap {
    position: relative;
    margin-bottom: clamp(10px, 2vh, 20px);
    flex-shrink: 0;
  }

  .zen-cover-btn {
    border: 0;
    background: transparent;
    padding: 0;
    cursor: pointer;
    display: block;
    border-radius: 14px;
  }

  .zen-cover-btn:focus-visible {
    outline: 2px solid var(--zen-accent);
    outline-offset: 4px;
  }

  .zen-cover-wrap::after {
    content: "";
    position: absolute;
    inset: -14px;
    border-radius: 24px;
    background: radial-gradient(circle, var(--zen-glow), transparent 70%); /* taste-skill-ignore: cover-hue ambience */
    opacity: 0;
    transition: opacity 0.8s ease;
    pointer-events: none;
  }

  .zen-app.is-playing .zen-cover-wrap::after {
    opacity: 1;
    animation: zenBreathe 4.5s ease-in-out infinite;
  }

  .zen-app.is-playing .zen-cover {
    animation: coverBreath 7s ease-in-out infinite;
  }

  @keyframes coverBreath {
    50% { transform: scale(1.022); }
  }

  @keyframes zenBreathe {
    50% { transform: scale(1.06); opacity: 0.65; }
  }

  .zen-cover {
    display: block;
    position: relative;
    z-index: 1;
    width: clamp(150px, 23vh, 228px);
    height: clamp(172px, 26vh, 260px);
    object-fit: cover;
    border-radius: 14px;
    margin: 0 auto;
    box-shadow: 0 24px 70px rgba(0, 0, 0, 0.55);
    border: 1px solid rgba(255, 255, 255, 0.18);
  }

  .zen-cover-fallback {
    display: flex;
    align-items: center;
    justify-content: center;
    font-family: Georgia, serif;
    font-size: 84px;
    font-weight: 700;
    color: #b4b4b4;
    background: #161616;
  }

  .zen-title {
    font-family: Georgia, serif;
    font-size: clamp(24px, 3.4vh, 34px);
    line-height: 1.12;
    margin: 0;
    font-weight: 600;
    letter-spacing: -0.01em;
    text-wrap: balance;
    text-shadow: 0 2px 24px rgba(0, 0, 0, 0.55);
  }

  .zen-author {
    margin-top: 6px;
    font-size: 14px;
    color: #b4b4b4;
  }

  .zen-chapter {
    margin-top: 8px;
    font-family: Georgia, serif;
    font-style: italic;
    font-size: 15px;
    color: #e6e6e6;
    max-width: 100%;
    text-shadow: 0 1px 14px rgba(0, 0, 0, 0.5);
  }

  .zen-chapter-btn {
    border: 1px solid transparent;
    background: transparent;
    color: inherit;
    font: inherit;
    cursor: pointer;
    display: inline-flex;
    align-items: center;
    justify-content: center;
    gap: 6px;
    padding: 4px 12px;
    border-radius: 999px;
    transition: background 0.15s ease, border-color 0.15s ease;
    overflow: hidden;
    max-width: 100%;
  }

  .zen-chapter-btn span:first-child {
    overflow: hidden;
    text-overflow: ellipsis;
    display: -webkit-box;
    -webkit-line-clamp: 2;
    line-clamp: 2;
    -webkit-box-orient: vertical;
  }

  .zen-chapter-btn:hover {
    background: rgba(255, 255, 255, 0.07);
    border-color: rgba(255, 255, 255, 0.12);
  }

  .zen-chapter-btn :global(svg) {
    flex-shrink: 0;
    opacity: 0.6;
  }

  .zen-stats {
    display: flex;
    align-items: center;
    justify-content: center;
    flex-wrap: wrap;
    gap: 10px;
    margin-top: 10px;
    font-size: 10.5px;
    font-weight: 600;
    letter-spacing: 0.14em;
    text-transform: uppercase;
    color: #ababab;
    font-variant-numeric: tabular-nums;
  }

  .zen-stat-dot {
    opacity: 0.5;
  }

  .zen-seek {
    width: 100%;
    margin-top: clamp(12px, 2.2vh, 20px);
    flex-shrink: 0;
  }

  .zen-track {
    position: relative;
    height: 26px;
    display: flex;
    align-items: center;
    cursor: pointer;
    touch-action: none;
    border-radius: 8px;
  }

  .zen-track:focus-visible {
    outline: 2px solid var(--zen-accent);
    outline-offset: 2px;
  }

  .zen-track-bar {
    position: relative;
    flex: 1;
    height: 6px;
    border-radius: 999px;
    background: rgba(255, 255, 255, 0.14);
    transition: height 0.15s ease;
  }

  .zen-track:hover .zen-track-bar {
    height: 8px;
  }

  .zen-track-fill {
    position: absolute;
    top: 0;
    bottom: 0;
    left: 0;
    border-radius: inherit;
    background: var(--zen-accent);
    box-shadow: 0 0 10px var(--zen-glow);
    pointer-events: none;
  }

  .zen-track-thumb {
    position: absolute;
    top: 50%;
    width: 14px;
    height: 14px;
    margin: -7px 0 0 -7px;
    border-radius: 50%;
    background: #e9e9e9;
    border: 1px solid rgba(255, 255, 255, 0.5);
    box-shadow: 0 0 10px var(--zen-glow);
    pointer-events: none;
    transition: transform 0.12s ease;
  }

  .zen-track:hover .zen-track-thumb {
    transform: scale(1.25);
  }

  .zen-chapters {
    display: flex;
    gap: 3px;
    margin-top: 4px;
  }

  .zen-seg {
    border: 0;
    padding: 4px 0;
    background: transparent;
    cursor: pointer;
    display: flex;
    align-items: center;
    border-radius: 3px;
  }

  .zen-seg:focus-visible {
    outline: 2px solid var(--zen-accent);
    outline-offset: 1px;
  }

  .zen-seg > span {
    display: block;
    width: 100%;
    height: 5px;
    border-radius: 3px;
    background: rgba(255, 255, 255, 0.14);
    transition: background 0.15s ease, box-shadow 0.15s ease;
    pointer-events: none;
  }

  .zen-seg:hover > span {
    background: rgba(255, 255, 255, 0.3);
  }

  .zen-seg.done > span {
    background: var(--zen-glow);
  }

  .zen-seg.now > span {
    background: var(--zen-accent);
    box-shadow: 0 0 8px var(--zen-glow);
  }

  .zen-times {
    display: flex;
    justify-content: space-between;
    align-items: center;
    font-size: 13px;
    color: #dddddd;
    margin-top: 4px;
    font-variant-numeric: tabular-nums;
  }

  .zen-time-flip {
    border: 0;
    background: transparent;
    color: inherit;
    font: inherit;
    font-variant-numeric: tabular-nums;
    cursor: pointer;
    padding: 2px 6px;
    border-radius: 5px;
    transition: background 0.15s ease;
  }

  .zen-time-flip:hover {
    background: rgba(255, 255, 255, 0.08);
  }

  .zen-transport {
    display: flex;
    justify-content: center;
    align-items: center;
    gap: clamp(14px, 3.5vw, 34px);
    margin-top: clamp(8px, 1.6vh, 14px);
    flex-shrink: 0;
  }

  .zen-play-wrap {
    position: relative;
    width: 96px;
    height: 96px;
    display: grid;
    place-items: center;
    flex-shrink: 0;
  }

  .zen-ring {
    position: absolute;
    inset: 0;
    width: 100%;
    height: 100%;
    transform: rotate(-90deg);
  }

  .zen-ring-track {
    fill: none;
    stroke: rgba(255, 255, 255, 0.13);
    stroke-width: 3;
  }

  .zen-ring-fill {
    fill: none;
    stroke-width: 3;
    stroke-linecap: round;
    filter: drop-shadow(0 0 5px var(--zen-glow));
    transition: stroke-dashoffset 0.5s linear;
  }

  .zen-play {
    position: relative;
    width: 78px;
    height: 78px;
    border-radius: 50%;
    border: 0;
    cursor: pointer;
    background: rgba(255, 255, 255, 0.94);
    color: #000000;
    display: grid;
    place-items: center;
    transition: transform 0.2s cubic-bezier(0.16, 1, 0.3, 1);
  }

  .zen-play:hover {
    transform: scale(1.08);
    background: #ffffff;
  }

  .zen-round {
    position: relative;
    display: grid;
    place-items: center;
    width: 54px;
    height: 54px;
    border-radius: 50%;
    background: transparent;
    border: 0;
    cursor: pointer;
    color: #f2f2f2;
    transition: background 0.15s;
  }

  .zen-round:hover:not(:disabled) {
    background: rgba(255, 255, 255, 0.08);
  }

  .zen-round:disabled {
    opacity: 0.3;
    cursor: default;
  }

  .zen-round small {
    position: absolute;
    font-size: 14px;
    font-weight: 600;
    top: 18px;
  }

  .zen-tools {
    display: grid;
    grid-template-columns: repeat(5, 1fr);
    width: 100%;
    margin-top: clamp(14px, 2.6vh, 26px);
    border-top: 1px solid rgba(255, 255, 255, 0.09);
    padding-top: 12px;
    flex-shrink: 0;
  }

  .zen-tools-wrap {
    position: relative;
    width: 100%;
    flex-shrink: 0;
  }

  .zen-pop {
    position: absolute;
    left: 50%;
    bottom: calc(100% + 12px);
    transform: translateX(-50%);
    width: min(430px, 100%);
    padding: 12px 14px;
    border-radius: 14px;
    background: rgba(20, 26, 40, 0.85);
    -webkit-backdrop-filter: var(--glass-blur);
    backdrop-filter: var(--glass-blur);
    border: 1px solid var(--glass-border);
    box-shadow: var(--glass-highlight), var(--glass-shadow);
    display: flex;
    flex-direction: column;
    gap: 10px;
    z-index: 6;
    animation: zenPopIn 0.18s cubic-bezier(0.16, 1, 0.3, 1);
  }

  @keyframes zenPopIn {
    from {
      opacity: 0;
      transform: translateX(-50%) translateY(8px);
    }
    to {
      opacity: 1;
      transform: translateX(-50%) translateY(0);
    }
  }

  .zen-pop-line {
    font-size: 12.5px;
    color: #ababab;
    text-align: center;
  }

  .zen-pop-line strong {
    color: #e6e6e6;
  }

  .zen-pop-pills {
    display: flex;
    flex-wrap: wrap;
    justify-content: center;
    gap: 6px;
  }

  .zen-pill {
    border: 1px solid rgba(255, 255, 255, 0.12);
    background: rgba(255, 255, 255, 0.05);
    color: #e6e6e6;
    border-radius: 999px;
    padding: 7px 13px;
    font-size: 12.5px;
    font-weight: 650;
    font-variant-numeric: tabular-nums;
    cursor: pointer;
    transition: background 0.13s ease, border-color 0.13s ease;
  }

  .zen-pill:hover {
    background: rgba(255, 255, 255, 0.11);
    border-color: rgba(255, 255, 255, 0.22);
  }

  .zen-pill.on {
    background: #c9952c;
    border-color: #c9952c;
    color: #fff;
  }

  .zen-pill-wide {
    padding-left: 16px;
    padding-right: 16px;
  }

  .zen-pill-danger {
    color: #ff7a7a;
    border-color: rgba(229, 83, 83, 0.4);
    background: rgba(229, 83, 83, 0.12);
  }

  .zen-pill-danger:hover {
    background: rgba(229, 83, 83, 0.22);
    border-color: rgba(229, 83, 83, 0.6);
  }

  .zen-tool {
    background: transparent;
    border: 0;
    border-right: 1px solid rgba(255, 255, 255, 0.07);
    min-height: 52px;
    cursor: pointer;
    color: #eeeeee;
    display: flex;
    flex-direction: column;
    align-items: center;
    justify-content: center;
    gap: 4px;
    transition: color 0.15s;
  }

  .zen-tool:last-child {
    border-right: 0;
  }

  .zen-tool:hover {
    color: #f2b33d;
  }

  .zen-tool-value {
    font-size: 16px;
    font-weight: 600;
  }

  .zen-tool-icon {
    display: grid;
    place-items: center;
  }

  .zen-tool.sleep-on .zen-tool-value {
    color: #f2b33d;
  }

  .zen-tool.sleep-on .zen-tool-label {
    color: #f2b33d;
  }

  .zen-mute-btn {
    border: 0;
    background: transparent;
    color: inherit;
    cursor: pointer;
    padding: 0;
    display: grid;
    place-items: center;
    border-radius: 6px;
    transition: color 0.15s;
  }

  .zen-mute-btn:hover {
    color: #f2b33d;
  }

  .zen-tool-label {
    font-size: 11px;
    color: #ababab;
  }

  .zen-vol-track {
    flex: 1;
    height: 24px;
    display: flex;
    align-items: center;
    cursor: pointer;
    touch-action: none;
    border-radius: 6px;
  }

  .zen-vol-track:focus-visible {
    outline: 2px solid var(--zen-accent);
    outline-offset: 2px;
  }

  .zen-vol-bar {
    position: relative;
    flex: 1;
    height: 4px;
    border-radius: 999px;
    background: rgba(255, 255, 255, 0.14);
  }

  .zen-vol-fill {
    position: absolute;
    top: 0;
    bottom: 0;
    left: 0;
    border-radius: inherit;
    background: #f2b33d;
    pointer-events: none;
  }

  .zen-vol-thumb {
    position: absolute;
    top: 50%;
    width: 10px;
    height: 10px;
    margin: -5px 0 0 -5px;
    border-radius: 50%;
    background: #e9e9e9;
    box-shadow: 0 0 8px var(--zen-glow);
    pointer-events: none;
  }

  .zen-pop-volrow {
    display: flex;
    align-items: center;
    gap: 10px;
  }

  .zen-pop-volpct {
    font-size: 12.5px;
    font-weight: 700;
    color: #e6e6e6;
    font-variant-numeric: tabular-nums;
    min-width: 42px;
    text-align: right;
  }

  /* Centered chapter sheet */
  .zen-sheet-wrap {
    position: absolute;
    inset: 0;
    z-index: 8;
    display: grid;
    place-items: center;
    padding: 20px;
    background: rgba(4, 5, 10, 0.45);
    -webkit-backdrop-filter: blur(6px);
    backdrop-filter: blur(6px);
    animation: zenFadeIn 0.18s ease-out;
  }

  @keyframes zenFadeIn {
    from { opacity: 0; }
    to { opacity: 1; }
  }

  .zen-sheet {
    width: min(480px, 94vw);
    max-height: min(62vh, 560px);
    display: flex;
    flex-direction: column;
    border-radius: 16px;
    background: rgba(20, 26, 40, 0.88);
    -webkit-backdrop-filter: var(--glass-blur);
    backdrop-filter: var(--glass-blur);
    border: 1px solid var(--glass-border);
    box-shadow: var(--glass-highlight), var(--glass-shadow);
    overflow: hidden;
    animation: zenPopCenter 0.2s cubic-bezier(0.16, 1, 0.3, 1);
  }

  @keyframes zenPopCenter {
    from {
      opacity: 0;
      transform: translateY(10px) scale(0.98);
    }
    to {
      opacity: 1;
      transform: translateY(0) scale(1);
    }
  }

  .zen-sheet-head {
    display: flex;
    align-items: center;
    justify-content: space-between;
    padding: 14px 14px 10px 18px;
    border-bottom: 1px solid rgba(255, 255, 255, 0.07);
  }

  .zen-sheet-head strong {
    font-family: Georgia, serif;
    font-size: 17px;
    font-weight: 600;
    color: #f2f2f2;
  }

  .zen-sheet-search {
    display: flex;
    align-items: center;
    gap: 8px;
    margin: 10px 14px 0;
    padding: 7px 10px;
    border-radius: 8px;
    background: rgba(0, 0, 0, 0.25);
    border: 1px solid rgba(255, 255, 255, 0.09);
    color: #949494;
  }

  .zen-sheet-search input {
    flex: 1;
    min-width: 0;
    border: 0;
    outline: 0;
    background: transparent;
    color: #e6e6e6;
    font-size: 13px;
  }

  .zen-sheet-clear {
    border: 0;
    background: transparent;
    color: #949494;
    cursor: pointer;
    display: grid;
    place-items: center;
    padding: 2px;
  }

  .zen-sheet-list {
    overflow-y: auto;
    padding: 10px 10px 14px;
    display: flex;
    flex-direction: column;
    gap: 2px;
  }

  .zen-sheet-empty {
    padding: 28px;
    text-align: center;
    color: #949494;
    font-size: 13.5px;
  }

  .zen-sheet-row {
    display: flex;
    align-items: center;
    gap: 12px;
    width: 100%;
    border: 1px solid transparent;
    background: transparent;
    border-radius: 9px;
    padding: 9px 12px;
    cursor: pointer;
    text-align: left;
    color: #e6e6e6;
    transition: background 0.13s ease;
  }

  .zen-sheet-row:hover {
    background: rgba(255, 255, 255, 0.06);
  }

  .zen-sheet-row.current {
    background: rgba(242, 179, 61, 0.12);
    border-color: rgba(242, 179, 61, 0.32);
  }

  .zen-sheet-num {
    font-size: 12px;
    font-weight: 700;
    color: #949494;
    min-width: 26px;
    text-align: right;
    font-variant-numeric: tabular-nums;
  }

  .zen-sheet-row.current .zen-sheet-num {
    color: #f2b33d;
  }

  .zen-sheet-title {
    flex: 1;
    min-width: 0;
    font-size: 13.5px;
    font-weight: 550;
    white-space: nowrap;
    overflow: hidden;
    text-overflow: ellipsis;
  }

  .zen-sheet-dur {
    font-size: 12px;
    color: #949494;
    font-variant-numeric: tabular-nums;
    flex-shrink: 0;
  }

  .zen-sheet-eq {
    display: inline-flex;
    align-items: flex-end;
    gap: 2px;
    height: 12px;
    flex-shrink: 0;
  }

  .zen-sheet-eq span {
    width: 2.5px;
    background: #c6f24e;
    border-radius: 1px;
    animation: zenEq 0.9s ease-in-out infinite alternate;
  }

  .zen-sheet-eq span:nth-child(1) { height: 40%; }
  .zen-sheet-eq span:nth-child(2) { height: 100%; animation-delay: 0.25s; }
  .zen-sheet-eq span:nth-child(3) { height: 65%; animation-delay: 0.12s; }

  @keyframes zenEq {
    from { transform: scaleY(0.35); }
    to { transform: scaleY(1); }
  }

  .zen-hint {
    margin: 14px 0 0;
    font-size: 11.5px;
    letter-spacing: 0.04em;
    color: #949494;
    flex-shrink: 0;
  }

  .zen-toast {
    position: absolute;
    left: 50%;
    bottom: 22px;
    transform: translateX(-50%);
    z-index: 10;
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 9px 18px;
    border-radius: 999px;
    background: var(--panel-solid);
    border: 1px solid var(--line-2);
    box-shadow: var(--float-shadow);
    color: #e6e6e6;
    font-size: 13px;
    font-weight: 600;
    white-space: nowrap;
    animation: zenToastIn 0.22s cubic-bezier(0.16, 1, 0.3, 1);
    pointer-events: none;
  }

  @keyframes zenToastIn {
    from {
      opacity: 0;
      transform: translateX(-50%) translateY(8px);
    }
    to {
      opacity: 1;
      transform: translateX(-50%) translateY(0);
    }
  }

  /* Short windows: compress further, drop the hint — never scroll. */
  @media (max-height: 740px) {
    .zen-cover {
      width: clamp(130px, 20vh, 170px);
      height: clamp(148px, 23vh, 194px);
    }

    .zen-hint {
      display: none;
    }

    .zen-tool {
      min-height: 46px;
    }

    .zen-center {
      padding-bottom: 12px;
    }
  }

  @media (prefers-reduced-motion: reduce) {
    .zen-bg,
    .zen-cover,
    .zen-cover-wrap::after,
    .zen-live-dot,
    .zen-ring-fill,
    .zen-center > *,
    .zen-toast,
    .zen-pop,
    .zen-sheet,
    .zen-sheet-wrap,
    .zen-sheet-eq span,
    .orb,
    .zen-dust span {
      animation: none !important;
      transition: none !important;
    }
  }
</style>
