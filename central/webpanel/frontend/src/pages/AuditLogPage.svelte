<script lang="ts">
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-audit" title="Audit Log" {active}>
  <Panel title="Recent actions" panelClass="audit-log-card">
    {#snippet headingDetails()}
      <p id="audit-status" class="muted" role="status" aria-live="polite">Select Audit Log to load recent actions.</p>
    {/snippet}
    {#snippet actions()}
      <div class="heading-actions"><span class="muted">Retained for 180 days</span><button id="refresh-audit" class="quiet-button" type="button">Refresh</button></div>
    {/snippet}
    <DataTable scrollClass="audit-log-table-scroll">
      {#snippet header()}
        <tr><th>Time</th><th>Action</th><th>Target</th><th>Outcome</th><th>Operator</th><th>Source</th></tr>
      {/snippet}
      <tbody id="audit-entries"><tr><td colspan="6" class="muted">Loading audit history…</td></tr></tbody>
    </DataTable>
  </Panel>
</Page>