<script lang="ts">
  import Icon from "../Icon.svelte";
  import type { ThemeSelection } from "../types";

  let {
    themeSelection = "midnight",
    onSelectTheme,
    accent = "#8a52fa",
    onSelectAccent,
    sleepFadeOut = true,
    onToggleSleepFade,
    folderPath = null,
    scanning = false,
    onRescan,
    onExportBackup,
    onRestoreBackup,
    onOpenShortcuts,
  }: {
    themeSelection?: ThemeSelection;
    onSelectTheme: (t: ThemeSelection) => void;
    accent?: string;
    onSelectAccent: (a: string) => void;
    sleepFadeOut?: boolean;
    onToggleSleepFade: () => void;
    folderPath?: string | null;
    scanning?: boolean;
    onRescan: () => void;
    onExportBackup: () => void;
    onRestoreBackup: (file: File) => Promise<string>;
    onOpenShortcuts: () => void;
  } = $props();

  let restoreNotice = $state("");
  let restoring = $state(false);

  const themes: Array<{ id: ThemeSelection; name: string; desc: string; color: string }> = [
    { id: "midnight", name: "Midnight", desc: "Slate & steel blue", color: "#6e85b7" },
    { id: "sepia", name: "Warm Sepia", desc: "Paper & amber", color: "#c48b59" },
    { id: "obsidian", name: "Obsidian", desc: "True black, mint accent", color: "#8ff0c0" },
    { id: "nord", name: "Nordic Frost", desc: "Arctic blues", color: "#88c0d0" },
    { id: "paper", name: "Paper", desc: "Warm light reading", color: "#e5dfc9" },
    { id: "system", name: "System", desc: "Match OS appearance", color: "#1a1a1a" },
  ];

  const accents = [
    ["Violet", "#8a52fa"], ["Blue", "#2f6fdb"], ["Sky", "#38bdf8"], ["Emerald", "#10b981"],
    ["Green", "#84cc16"], ["Amber", "#d99a1f"], ["Orange", "#f97316"], ["Red", "#ef4444"],
    ["Rose", "#e11d48"], ["Pink", "#ec4899"], ["Bronze", "#a16207"], ["Teal", "#14b8a6"],
    ["Cyan", "#22d3ee"], ["Slate", "#94a3b8"], ["Gray", "#a1a1aa"],
  ] as const;

  async function onRestoreFile(e: Event) {
    const input = e.target as HTMLInputElement;
    const file = input.files?.[0];
    if (!file) return;
    restoring = true;
    restoreNotice = "";
    try {
      restoreNotice = await onRestoreBackup(file);
    } catch (err) {
      restoreNotice = err instanceof Error ? err.message : "Restore failed.";
    } finally {
      restoring = false;
      input.value = "";
    }
  }
</script>

<div class="view">
  <header class="head">
    <h1 class="display">Settings</h1>
    <p class="sub">Tune the room to your listening.</p>
  </header>

  <section class="block">
    <h3 class="overline">Theme</h3>
    <div class="theme-grid">
      {#each themes as t (t.id)}
        <button class="theme-card" class:active={themeSelection === t.id} onclick={() => onSelectTheme(t.id)} aria-pressed={themeSelection === t.id}>
          <span class="theme-swatch" style={`background: ${t.color}`}></span>
          <span class="theme-info"><span class="theme-name">{t.name}</span><span class="theme-desc">{t.desc}</span></span>
          {#if themeSelection === t.id}<span class="theme-check"><Icon name="check" size={13} /></span>{/if}
        </button>
      {/each}
    </div>
  </section>

  <section class="block">
    <h3 class="overline">Accent</h3>
    <div class="swatches">
      {#each accents as [name, value] (value)}
        <button
          class="swatch"
          class:active={accent === value}
          style={`--sw: ${value}`}
          onclick={() => onSelectAccent(value)}
          title={name}
          aria-label={`Accent ${name}`}
          aria-pressed={accent === value}
        ><span class="swatch-dot"></span></button>
      {/each}
    </div>
  </section>

  <section class="block">
    <h3 class="overline">Playback</h3>
    <div class="row-setting">
      <div class="row-text">
        <strong>Sleep timer fade-out</strong>
        <small>Volume eases to silence over the last seconds when the sleep timer ends.</small>
      </div>
      <button class="toggle" class:on={sleepFadeOut} role="switch" aria-checked={sleepFadeOut} aria-label="Sleep timer fade-out" onclick={onToggleSleepFade}><span></span></button>
    </div>
  </section>

  <section class="block">
    <h3 class="overline">Library</h3>
    <div class="row-setting">
      <div class="row-text">
        <strong>Library folder</strong>
        <small class="path" title={folderPath ?? "No folder selected"}>{folderPath ?? "No folder selected"}</small>
      </div>
      <button class="btn-ghost" onclick={onRescan} disabled={scanning || !folderPath}>
        {#if scanning}Scanning…{:else}<Icon name="scan" size={15} /> Rescan{/if}
      </button>
    </div>
  </section>

  <section class="block">
    <h3 class="overline">Backup</h3>
    <div class="row-setting">
      <div class="row-text">
        <strong>Export library data</strong>
        <small>Positions, favorites and bookmarks as a JSON file.</small>
      </div>
      <button class="btn-ghost" onclick={onExportBackup}><Icon name="download" size={15} /> Export</button>
    </div>
    <div class="row-setting">
      <div class="row-text">
        <strong>Restore from file</strong>
        <small>Re-applies positions, favorites and bookmarks for books already in your library. New books need a rescan.</small>
      </div>
      <label class="btn-ghost restore">
        <Icon name="folder" size={15} /> Restore…
        <input type="file" accept=".json,application/json" onchange={onRestoreFile} style="display: none" />
      </label>
    </div>
    {#if restoring}<p class="notice">Restoring…</p>{:else if restoreNotice}<p class="notice">{restoreNotice}</p>{/if}
  </section>

  <section class="block">
    <h3 class="overline">Reference</h3>
    <button class="row-setting link" onclick={onOpenShortcuts}>
      <div class="row-text"><strong>Keyboard shortcuts</strong><small>Every binding, in one list.</small></div>
      <Icon name="chevron-right" size={16} />
    </button>
  </section>
</div>

<style>
  .view { height: 100%; overflow-y: auto; padding: 24px 30px 24px; max-width: 880px; }
  .head h1 { font-size: 30px; }
  .sub { color: var(--text-2); font-size: 12px; margin-top: 4px; }

  .block { margin-top: 26px; }
  .block h3 { margin-bottom: 10px; }

  .theme-grid { display: grid; grid-template-columns: repeat(auto-fill, minmax(220px, 1fr)); gap: 8px; }
  .theme-card {
    position: relative;
    display: flex; align-items: center; gap: 12px;
    height: 62px; padding: 0 12px;
    border-radius: var(--r-m);
    border: 1px solid var(--line-2);
    background: var(--raised);
    text-align: left;
    transition: background 0.15s ease, color 0.15s ease, border-color 0.15s ease;
  }
  .theme-card:hover { border-color: var(--line-3); background: var(--raised-hover); }
  .theme-card.active { border-color: #ffffff; box-shadow: none; }
  .theme-swatch { width: 34px; height: 34px; border-radius: 10px; border: 1px solid rgba(255, 255, 255, 0.18); flex: 0 0 34px; }
  .theme-info { display: flex; flex-direction: column; gap: 1px; }
  .theme-name { font-size: 12.5px; font-weight: 600; }
  .theme-desc { font-size: 10px; color: var(--text-3); }
  .theme-check { position: absolute; top: 8px; right: 8px; color: var(--accent-2); }

  .swatches { display: flex; gap: 10px; flex-wrap: wrap; }
  .swatch { padding: 3px; border-radius: 50%; border: 1px solid transparent; }
  .swatch-dot { display: block; width: 26px; height: 26px; border-radius: 50%; background: var(--sw); border: 1px solid rgba(255, 255, 255, 0.16); }
  .swatch:hover { transform: scale(1.12); }
  .swatch.active { border-color: var(--line-3); box-shadow: 0 0 0 2px var(--void), 0 0 0 4px #ffffff; }

  .row-setting {
    display: flex; align-items: center; justify-content: space-between; gap: 20px;
    padding: 12px 14px; border-radius: var(--r-m);
    border: 1px solid var(--line); background: var(--raised);
    margin-bottom: 8px; text-align: left;
  }
  .row-text { display: flex; flex-direction: column; gap: 3px; min-width: 0; }
  .row-text strong { font-size: 12.5px; }
  .row-text small { font-size: 10.5px; color: var(--text-3); line-height: 1.45; }
  .path { overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 380px; }
  .row-setting.link { width: 100%; cursor: pointer; transition: border-color 0.15s ease; }
  .row-setting.link:hover { border-color: var(--line-3); }

  .toggle {
    position: relative; flex: 0 0 40px; width: 40px; height: 22px;
    border-radius: var(--r-pill); background: var(--line-2);
    transition: background 0.2s ease;
  }
  .toggle span {
    position: absolute; top: 3px; left: 3px;
    width: 16px; height: 16px; border-radius: 50%; background: #b4b4b4;
    transition: transform 0.2s ease;
  }
  .toggle.on { background: #ffffff; }
  .toggle.on span { transform: translateX(18px); background: #111111; }

  .notice { color: var(--text-2); font-size: 11px; margin-top: 2px; }
</style>
