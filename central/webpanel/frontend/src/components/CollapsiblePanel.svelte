<script lang="ts">
  import type { Snippet } from "svelte";

  let {
    title,
    panelClass = "",
    summaryClass = "",
    contentClass = "",
    open = false,
    actions,
    children
  } = $props<{
    title: string;
    panelClass?: string;
    summaryClass?: string;
    contentClass?: string;
    open?: boolean;
    actions?: Snippet;
    children: Snippet;
  }>();
</script>

<details class={`card ${panelClass}`.trim()} {open}>
  <summary class={`card-heading ${summaryClass}`.trim()}>
    <h2>{title}</h2>
    {#if actions}
      {@render actions()}
    {/if}
  </summary>
  <div class={contentClass}>
    {@render children()}
  </div>
</details>