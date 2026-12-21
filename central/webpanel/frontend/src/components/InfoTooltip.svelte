<script lang="ts">
  import type { Snippet } from "svelte";

  let { label, tooltipId, wrapperClass = "filter-info", children } = $props<{
    label: string;
    tooltipId: string;
    wrapperClass?: string;
    children: Snippet;
  }>();
</script>

<div class={wrapperClass}>
  <button type="button" class="filter-info-button" aria-label={label} aria-describedby={tooltipId}>
    <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M12 16v-4m0-4h.01M22 12a10 10 0 1 1-20 0 10 10 0 0 1 20 0Z" /></svg>
  </button>
  <span id={tooltipId} class="filter-info-tooltip" role="tooltip">
    {@render children()}
  </span>
</div>