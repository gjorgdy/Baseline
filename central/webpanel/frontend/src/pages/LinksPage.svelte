<script lang="ts">
  import CollapsiblePanel from "../components/CollapsiblePanel.svelte";
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-links" title="Links" {active}>
  <div class="resource-grid single-resource-grid">
    <div class="link-user-filter-control page-filter-panel">
      <label for="link-user-filter">Filter links by user</label>
      <select id="link-user-filter" data-filter-clear data-clear-query-params="user"><option value="">All users</option></select>
    </div>
    <CollapsiblePanel title="Discord links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#discord-account-links" searchPlaceholder="Search Discord links" searchLabel="Search Discord links" createResource="account-link-discord" createLabel="Create link" />
      {/snippet}
        <DataTable tableClass="account-identity-table">
          {#snippet header()}
            <tr><th>User</th><th>Discord username</th><th>Discord user ID</th><th data-actions-column>Actions</th></tr>
          {/snippet}
          <tbody id="discord-account-links"><tr><td colspan="4" class="muted">Loading Discord links…</td></tr></tbody>
        </DataTable>
    </CollapsiblePanel>
    <CollapsiblePanel title="Minecraft links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#minecraft-account-links" searchPlaceholder="Search Minecraft links" searchLabel="Search Minecraft links" createResource="account-link-minecraft" createLabel="Create link" />
      {/snippet}
        <DataTable tableClass="account-identity-table">
          {#snippet header()}
            <tr><th>User</th><th>Minecraft username</th><th>Minecraft UUID</th><th data-actions-column>Actions</th></tr>
          {/snippet}
          <tbody id="minecraft-account-links"><tr><td colspan="4" class="muted">Loading Minecraft links…</td></tr></tbody>
        </DataTable>
    </CollapsiblePanel>
    <CollapsiblePanel title="Hytale links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#hytale-account-links" searchPlaceholder="Search Hytale links" searchLabel="Search Hytale links" createResource="account-link-hytale" createLabel="Create link" />
      {/snippet}
        <DataTable tableClass="account-identity-table">
          {#snippet header()}
            <tr><th>User</th><th>Hytale username</th><th>Hytale UUID</th><th data-actions-column>Actions</th></tr>
          {/snippet}
          <tbody id="hytale-account-links"><tr><td colspan="4" class="muted">Loading Hytale links…</td></tr></tbody>
        </DataTable>
    </CollapsiblePanel>
    <CollapsiblePanel title="Unofficial platform links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#other-platform-account-links" searchPlaceholder="Search platform links" searchLabel="Search unofficial platform links" createResource="account-link-unofficial" createLabel="Create link" />
      {/snippet}
        <DataTable tableClass="account-identity-table other-platform-account-table">
          {#snippet header()}
            <tr><th>User</th><th>Platform</th><th>External ID</th><th data-actions-column>Actions</th></tr>
          {/snippet}
          <tbody id="other-platform-account-links"><tr><td colspan="4" class="muted">Loading unofficial platform links…</td></tr></tbody>
        </DataTable>
    </CollapsiblePanel>
  </div>
</Page>