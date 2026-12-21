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
    element = "div",
    searchValue = $bindable(""),
    onSearch,
    onCreate,
    createDisabled = false,
    createHidden = false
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
    searchValue?: string;
    onSearch?: (value: string) => void;
    onCreate?: () => void;
    createDisabled?: boolean;
    createHidden?: boolean;
  }>();

  function handleSearchInput(event: Event) {
    onSearch?.((event.currentTarget as HTMLInputElement).value);
  }

  function handleCreateClick(event: MouseEvent) {
    if (!onCreate) return;
    event.stopPropagation();
    onCreate();
  }

  function clearSearch(event: MouseEvent) {
    event.stopPropagation();
    const input = (event.currentTarget as HTMLElement).parentElement?.querySelector("input");
    searchValue = "";
    if (input) {
      input.value = "";
      input.dispatchEvent(new Event("input", { bubbles: true }));
    }
    onSearch?.("");
    input?.focus();
  }
</script>

<svelte:element this={element} class={actionsClass}>
  {#snippet searchField()}
    <input
      id={searchId}
      type="search"
      data-table-search={searchTarget}
      data-clear-query-params={clearQueryParams}
      data-svelte-filter-control=""
      bind:value={searchValue}
      placeholder={searchPlaceholder}
      aria-label={searchLabel}
      oninput={onSearch ? handleSearchInput : undefined}
    >
  {/snippet}
  <div class="filter-control-with-clear">
    {@render searchField()}
    <button class="quiet-button filter-clear-button" type="button" data-filter-clear-button
            aria-label={`Clear ${searchLabel}`} title={`Clear ${searchLabel}`}
            onclick={clearSearch}>
      <svg viewBox="0 0 16 16" aria-hidden="true" focusable="false"><path d="M4 4l8 8M12 4l-8 8" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" /></svg>
    </button>
  </div>
  <button class="quiet-button" type="button" data-create-resource={createResource}
          disabled={createDisabled} hidden={createHidden} onclick={handleCreateClick}>{createLabel}</button>
</svelte:element>