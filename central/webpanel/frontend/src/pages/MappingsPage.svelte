<script lang="ts">
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-discord" title="Mappings" {active}>
  <div class="resource-grid single-resource-grid">
    <div class="discord-mapping-list">
      <Panel title="Channel mappings" titleId="channel-mappings-title">
        {#snippet actions()}
          <ResourceTableActions searchTarget="#channel-mappings" searchPlaceholder="Search channel mappings" searchLabel="Search channel mappings" createResource="channel-mapping" createLabel="Create mapping" />
        {/snippet}
        <DataTable tableClass="discord-mapping-table">
          {#snippet header()}
            <tr><th>Channel</th><th>Discord channel ID</th><th data-actions-column>Actions</th></tr>
          {/snippet}
          <tbody id="channel-mappings"><tr><td colspan="3" class="muted">Loading mappings…</td></tr></tbody>
        </DataTable>
      </Panel>
      <Panel title="Role mappings" titleId="role-mappings-title">
        {#snippet actions()}
          <ResourceTableActions searchTarget="#discord-role-mappings" searchPlaceholder="Search role mappings" searchLabel="Search role mappings" createResource="role-mapping" createLabel="Create mapping" />
        {/snippet}
        <DataTable tableClass="discord-mapping-table">
          {#snippet header()}
            <tr><th>Role</th><th>Discord role ID</th><th data-actions-column>Actions</th></tr>
          {/snippet}
          <tbody id="discord-role-mappings"><tr><td colspan="3" class="muted">Loading mappings…</td></tr></tbody>
        </DataTable>
      </Panel>
    </div>
  </div>
</Page>