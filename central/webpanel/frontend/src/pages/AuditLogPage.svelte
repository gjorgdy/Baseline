<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-audit" class="view" class:active aria-label="Audit Log" hidden={!active}>
  <Panel title="Recent actions" panelClass="audit-log-card">
    {#snippet headingDetails()}
      <p id="audit-status" class="muted" role="status" aria-live="polite">Select Audit Log to load recent actions.</p>
    {/snippet}
    {#snippet actions()}
      <div class="heading-actions"><span class="muted">Retained for 180 days</span><button id="refresh-audit" class="quiet-button" type="button">Refresh</button></div>
    {/snippet}
    <div class="table-scroll audit-log-table-scroll"><table>
      <thead><tr><th>Time</th><th>Action</th><th>Target</th><th>Outcome</th><th>Operator</th><th>Source</th></tr></thead>
      <tbody id="audit-entries"><tr><td colspan="6" class="muted">Loading audit history…</td></tr></tbody>
    </table></div>
  </Panel>
</section>