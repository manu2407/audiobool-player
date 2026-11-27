<script lang="ts">
  import Icon from "../Icon.svelte";

  let { open = false, onClose }: { open?: boolean; onClose: () => void } = $props();

  const groups: Array<{ title: string; keys: Array<[string, string]> }> = [
    {
      title: "Playback",
      keys: [
        ["Space", "Play / pause"],
        ["←", "Back 15 seconds"],
        ["→", "Forward 30 seconds"],
        ["Ctrl →", "Next chapter"],
        ["M", "Mute / unmute"],
        ["S", "Sleep timer"],
        ["D", "Cycle DSP preset"],
      ],
    },
    {
      title: "Library",
      keys: [
        ["B", "Bookmark current position"],
        ["F", "Toggle favorite"],
        ["Ctrl K", "Command palette"],
        ["Ctrl B", "Collapse / expand sidebar"],
      ],
    },
    {
      title: "Views",
      keys: [
        ["Z", "Toggle Zen mode"],
        ["1", "Library"],
        ["2", "Discover"],
        ["3", "Now Playing"],
        ["4", "Zen mode"],
        ["?", "This list"],
      ],
    },
    {
      title: "General",
      keys: [
        ["Esc", "Close panel / exit Zen"],
        ["Tab", "Move focus"],
      ],
    },
  ];
</script>

{#if open}
  <div class="modal-backdrop" role="presentation" onclick={onClose} onkeydown={() => {}}>
    <div class="modal zen-panel" role="dialog" aria-label="Keyboard shortcuts" tabindex="-1">
      <header class="head">
        <h2 class="display">Keyboard shortcuts</h2>
        <button class="icon-btn" onclick={onClose} title="Close" aria-label="Close shortcuts">
          <Icon name="close" size={18} />
        </button>
      </header>
      <div class="groups">
        {#each groups as group (group.title)}
          <section>
            <h3 class="overline">{group.title}</h3>
            <ul>
              {#each group.keys as [key, action] (key)}
                <li><kbd>{key}</kbd><span>{action}</span></li>
              {/each}
            </ul>
          </section>
        {/each}
      </div>
    </div>
  </div>
{/if}

<style>
  .head { display: flex; align-items: center; justify-content: space-between; margin-bottom: 16px; }
  .head h2 { font-size: 19px; }
  .groups { display: grid; grid-template-columns: 1fr 1fr; gap: 18px 26px; }
  section h3 { margin-bottom: 8px; }
  ul { list-style: none; margin: 0; padding: 0; display: flex; flex-direction: column; gap: 6px; }
  li { display: flex; align-items: center; gap: 10px; font-size: 12px; color: var(--text-2); }
  kbd {
    min-width: 34px; text-align: center;
    padding: 2px 7px; border: 1px solid var(--line-2); border-bottom-width: 2px;
    border-radius: 5px; font-size: 10.5px; color: var(--text);
    background: var(--raised); font-family: var(--sans);
  }
  @media (max-width: 560px) { .groups { grid-template-columns: 1fr; } }
</style>
