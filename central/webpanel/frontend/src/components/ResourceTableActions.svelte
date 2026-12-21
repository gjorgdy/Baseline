<script lang="ts">
  let {
    searchTarget,
    searchPlaceholder,
    searchLabel,
    createResource,
    createLabel,
    searchId,
    clearQueryParams,
    actionsClass = "heading-actions resource-heading-actions",
    element = "div"
  } = $props<{
    searchTarget: string;
    searchPlaceholder: string;
    searchLabel: string;
    createResource: string;
    createLabel: string;
    searchId?: string;
    clearQueryParams?: string;
    actionsClass?: string;
    element?: "div" | "span";
  }>();
</script>

<svelte:element this={element} class={actionsClass}>
  <input
    id={searchId}
    type="search"
    data-table-search={searchTarget}
    data-clear-query-params={clearQueryParams}
    placeholder={searchPlaceholder}
    aria-label={searchLabel}
  >
  <button class="quiet-button" type="button" data-create-resource={createResource}>{createLabel}</button>
</svelte:element>