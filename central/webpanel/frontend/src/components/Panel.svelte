<script lang="ts">
  import type { Snippet } from "svelte";

  let {
    title,
    titleId,
    panelId,
    panelClass = "",
    element = "section",
    hidden = false,
    viewerHide = false,
    ariaLabel,
    headingDetails,
    actions,
    children
  } = $props<{
    title: string;
    titleId?: string;
    panelId?: string;
    panelClass?: string;
    element?: "section" | "aside";
    hidden?: boolean;
    viewerHide?: boolean;
    ariaLabel?: string;
    headingDetails?: Snippet;
    actions?: Snippet;
    children: Snippet;
  }>();
</script>

<svelte:element
  this={element}
  id={panelId}
  class={`card ${panelClass}`.trim()}
  aria-labelledby={titleId}
  aria-label={ariaLabel}
  hidden={hidden}
  data-viewer-hide={viewerHide ? "" : undefined}
>
  <div class="card-heading">
    <div>
      <h2 id={titleId}>{title}</h2>
      {#if headingDetails}
        {@render headingDetails()}
      {/if}
    </div>
    {#if actions}
      {@render actions()}
    {/if}
  </div>
  {@render children()}
</svelte:element>