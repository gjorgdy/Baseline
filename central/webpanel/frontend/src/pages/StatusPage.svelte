<script lang="ts">
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-status" title="Status" {active}>
  <div class="settings-layout">
    <Panel title="Webhook delivery status" titleId="discord-deliveries-title" panelClass="status-panel">
      {#snippet headingDetails()}
        <p class="muted">Recent delivery attempts and retries; message bodies are not stored.</p>
      {/snippet}
      {#snippet actions()}
        <button id="refresh-discord-deliveries" class="quiet-button" type="button">Refresh</button>
      {/snippet}
      <p id="discord-deliveries-status" class="muted" role="status" aria-live="polite">Select Status to load delivery history.</p>
      <div id="discord-deliveries" class="discord-delivery-list"></div>
    </Panel>
    <Panel title="Discord diagnostics" titleId="discord-diagnostics-title" panelClass="status-panel">
      {#snippet headingDetails()}
        <p class="muted">Recent permission and integration warnings with setup guidance.</p>
      {/snippet}
      <div id="discord-diagnostics" class="discord-diagnostic-list" aria-live="polite"></div>
    </Panel>
  </div>
</Page>