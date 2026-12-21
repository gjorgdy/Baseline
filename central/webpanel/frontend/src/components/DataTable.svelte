<script lang="ts">
  import type { Snippet } from "svelte";

  let { tableClass = "", scrollClass = "", header, children } = $props<{
    tableClass?: string;
    scrollClass?: string;
    header: Snippet;
    children: Snippet;
  }>();
</script>

<div class={`table-scroll ${scrollClass}`.trim()}>
  <table class={tableClass || undefined}>
    <thead>{@render header()}</thead>
    {@render children()}
  </table>
</div>