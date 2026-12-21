<script lang="ts">
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-roles" title="Roles" {active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Defined roles" titleId="defined-roles-title">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#roles" searchPlaceholder="Search roles" searchLabel="Search roles" createResource="role" createLabel="Create role" />
      {/snippet}
      <DataTable tableClass="scope-resource-table">
        {#snippet header()}
          <tr><th>Scope</th><th>Role ID</th><th>Display name</th><th>Color</th><th>Priority</th><th>Parent role</th><th data-actions-column>Actions</th></tr>
        {/snippet}
        <tbody id="roles"><tr><td colspan="7" class="muted">Loading roles…</td></tr></tbody>
      </DataTable>
    </Panel>
    <Panel title="Role tree" titleId="role-tree-title" panelClass="role-hierarchy-card">
      <div id="role-hierarchy" class="role-tree-container" aria-live="polite"><p class="empty-state">Loading role hierarchy…</p></div>
    </Panel>
  </div>
</Page>