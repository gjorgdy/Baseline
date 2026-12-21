<script lang="ts">
  import type { Snippet } from "svelte";

  const PAGE_TRANSITION_MILLISECONDS = 180;

  let { viewId, title, active, children } = $props<{
    viewId: string;
    title: string;
    active: boolean;
    children: Snippet;
  }>();
  let visible = $state(false);

  $effect(() => {
    if (active) {
      visible = true;
      return;
    }
    if (!visible) return;
    const duration = window.matchMedia?.("(prefers-reduced-motion: reduce)").matches
      ? 1 : PAGE_TRANSITION_MILLISECONDS;
    const timeout = window.setTimeout(() => visible = false, duration);
    return () => window.clearTimeout(timeout);
  });
</script>

<section id={viewId} class="view" class:active class:view-leaving={!active && visible}
         aria-label={title} aria-hidden={!active} inert={!active} hidden={!visible}>
  {@render children()}
</section>