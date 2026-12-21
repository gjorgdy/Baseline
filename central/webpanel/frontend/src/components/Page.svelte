<script lang="ts">
  import type { Snippet } from "svelte";

  let { viewId, title, active, children } = $props<{
    viewId: string;
    title: string;
    active: boolean;
    children: Snippet;
  }>();
</script>

<section id={viewId} class="view" class:active aria-label={title} hidden={!active}>
  {@render children()}
</section>