<script lang="ts">
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active, auditEntries, auditStatus } = $props<{
    active: boolean;
    auditEntries: any[];
    auditStatus: string;
  }>();

  function refreshAudit() {
    document.dispatchEvent(new Event("baseline-admin-refresh-audit"));
  }

  function formatTarget(target: string | null) {
    if (!target) return "—";
    try {
      const values = JSON.parse(target);
      return Object.entries(values).map(([name, value]) => `${name}: ${value}`).join(", ") || "—";
    } catch {
      return target;
    }
  }
</script>

<Page viewId="view-audit" title="Audit Log" {active}>
  <Panel title="Recent actions" panelClass="audit-log-card">
    {#snippet headingDetails()}
      <p id="audit-status" class="muted" role="status" aria-live="polite">{auditStatus}</p>
    {/snippet}
    {#snippet actions()}
      <div class="heading-actions"><span class="muted">Retained for 180 days</span><button id="refresh-audit" class="quiet-button" type="button" onclick={refreshAudit}>Refresh</button></div>
    {/snippet}
    <DataTable scrollClass="audit-log-table-scroll">
      {#snippet header()}
        <tr><th>Time</th><th>Action</th><th>Target</th><th>Outcome</th><th>Operator</th><th>Source</th></tr>
      {/snippet}
      <tbody id="audit-entries">
        {#if auditEntries.length}
          {#each auditEntries as entry, index (index)}
            {@const occurredAt = new Date(entry.occurredAt)}
            <tr>
              <td>{Number.isNaN(occurredAt.getTime()) ? entry.occurredAt || "—" : occurredAt.toLocaleString()}</td>
              <td>{entry.action || "—"}</td>
              <td>{formatTarget(entry.target)}</td>
              <td>{entry.outcome === "success" ? "Succeeded" : "Failed"}</td>
              <td>{entry.operatorIdentity || "Unauthenticated"}</td>
              <td>{entry.sourceAddress || "—"}</td>
            </tr>
          {/each}
        {:else}
          <tr><td colspan="6" class="muted">{auditStatus === "Audit history is unavailable." ? auditStatus : "No administrative actions recorded."}</td></tr>
        {/if}
      </tbody>
    </DataTable>
  </Panel>
</Page>