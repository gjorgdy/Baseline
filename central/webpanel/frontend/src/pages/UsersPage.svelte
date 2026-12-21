<script lang="ts">
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import DataTable from "../components/DataTable.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-accounts" title="Users" {active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Users">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#accounts" searchId="account-filter" clearQueryParams="user search" searchPlaceholder="Search users" searchLabel="Search users" createResource="account" createLabel="Create user" />
      {/snippet}
      <DataTable tableClass="account-identity-table">
        {#snippet header()}
          <tr><th>Account ID</th><th>Nickname</th><th>Links</th><th>Roles</th><th>Created</th><th data-actions-column>Actions</th></tr>
        {/snippet}
        <tbody id="accounts"><tr><td colspan="6" class="muted">Loading users…</td></tr></tbody>
      </DataTable>
    </Panel>
  </div>
</Page>