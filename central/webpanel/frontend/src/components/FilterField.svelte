<script lang="ts">
  import type { Snippet } from "svelte";

  let { label, fieldId, containerId, hidden = false, children } = $props<{
    label: string;
    fieldId: string;
    containerId?: string;
    hidden?: boolean;
    children: Snippet;
  }>();
</script>

<div id={containerId} class="filter-field" {hidden}>
  <label for={fieldId}>{label}</label>
  {@render children()}
</div>