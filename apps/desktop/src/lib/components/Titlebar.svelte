<script lang="ts">
  import { onMount } from "svelte";
  import { isTauri } from "@tauri-apps/api/core";
  import { getCurrentWindow } from "@tauri-apps/api/window";
  import Icon from "../Icon.svelte";

  let { contextTitle = null }: { contextTitle?: string | null } = $props();

  const desktop = isTauri();
  let maximized = $state(false);

  async function refreshMaximized() {
    if (!desktop) return;
    try {
      maximized = await getCurrentWindow().isMaximized();
    } catch {}
  }
  const minimize = () => getCurrentWindow().minimize().catch(() => {});
  async function toggleMaximize() {
    try {
      await getCurrentWindow().toggleMaximize();
      await refreshMaximized();
    } catch {}
  }
  const close = () => getCurrentWindow().close().catch(() => {});

  onMount(() => void refreshMaximized());
</script>

<header class="titlebar" data-tauri-drag-region aria-label="Window title bar">
  <div class="tb-brand">
    <span class="tb-mark"><Icon name="headphones" size={13} /></span>
    <span class="tb-name">Audiobooks</span>
  </div>

  <div
    class="tb-drag"
    data-tauri-drag-region
    role="button"
    tabindex="-1"
    ondblclick={toggleMaximize}
    title={contextTitle ?? "Drag to move · double-click to maximize"}
  >
    {#if contextTitle}<span class="tb-context">{contextTitle}</span>{/if}
  </div>

  {#if desktop}
    <div class="tb-controls">
      <button class="tb-btn" onclick={minimize} title="Minimize" aria-label="Minimize window">
        <Icon name="minus" size={15} />
      </button>
      <button
        class="tb-btn"
        onclick={toggleMaximize}
        title={maximized ? "Restore" : "Maximize"}
        aria-label={maximized ? "Restore window" : "Maximize window"}
      >
        <Icon name={maximized ? "restore" : "maximize"} size={13} />
      </button>
      <button class="tb-btn tb-close" onclick={close} title="Close" aria-label="Close window">
        <Icon name="close" size={15} />
      </button>
    </div>
  {/if}
</header>

<style>
  .titlebar {
    height: var(--titlebar-h);
    display: grid;
    grid-template-columns: auto 1fr auto;
    align-items: center;
    background: var(--ink);
    border-bottom: 1px solid var(--line);
    padding: 0 6px 0 14px;
    user-select: none;
    position: relative;
    z-index: 30;
  }
  .tb-brand { display: flex; align-items: center; gap: 8px; }
  .tb-mark {
    display: grid; place-items: center;
    width: 20px; height: 20px; border-radius: 6px;
    background: var(--faint);
    color: var(--accent-2);
  }
  .tb-name { font-family: var(--serif); font-size: 13px; font-weight: 600; letter-spacing: 0.02em; color: var(--text-2); }
  .tb-drag { height: 100%; display: flex; align-items: center; justify-content: center; }
  .tb-context {
    font-size: 11px; color: var(--text-3); max-width: 46vw;
    overflow: hidden; text-overflow: ellipsis; white-space: nowrap;
  }
  .tb-controls { display: flex; align-items: center; gap: 2px; }
  .tb-btn {
    width: 38px; height: 28px; border-radius: 6px;
    display: grid; place-items: center;
    color: var(--text-3);
    transition: background 0.12s ease, color 0.12s ease;
  }
  .tb-btn:hover { background: rgba(184, 171, 216, 0.1); color: var(--text); }
  .tb-close:hover { background: rgba(240, 101, 90, 0.18); color: #ff8a80; }
</style>
