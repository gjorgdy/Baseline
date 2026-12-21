<script lang="ts">
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-channels" title="Channels" {active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Channels" titleId="channels-title">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#channels" searchPlaceholder="Search channels" searchLabel="Search channels" createResource="channel" createLabel="Create channel" />
      {/snippet}
      <DataTable tableClass="scope-resource-table">
        {#snippet header()}
          <tr><th>Scope</th><th>Channel ID</th><th>Display name</th><th data-actions-column>Actions</th></tr>
        {/snippet}
        <tbody id="channels"><tr><td colspan="4" class="muted">Loading channels…</td></tr></tbody>
      </DataTable>
    </Panel>
  </div>
</Page>