<script lang="ts">
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active, discordDiagnostics, discordDeliveries, deliveryStatus } = $props<{
    active: boolean;
    discordDiagnostics: any[];
    discordDeliveries: any[];
    deliveryStatus: string;
  }>();

  function refreshDiscordStatus() {
    document.dispatchEvent(new Event("baseline-admin-refresh-discord-status"));
  }
</script>

<Page viewId="view-status" title="Status" {active}>
  <div class="settings-layout">
    <Panel title="Webhook delivery status" titleId="discord-deliveries-title" panelClass="status-panel">
      {#snippet headingDetails()}
        <p class="muted">Recent delivery attempts and retries; message bodies are not stored.</p>
      {/snippet}
      {#snippet actions()}
        <button id="refresh-discord-deliveries" class="quiet-button" type="button" onclick={refreshDiscordStatus}>Refresh</button>
      {/snippet}
      <p id="discord-deliveries-status" class="muted" role="status" aria-live="polite">{deliveryStatus}</p>
      <div id="discord-deliveries" class="discord-delivery-list">
        {#if discordDeliveries.length}
          {#each discordDeliveries as delivery (`${delivery.operation}-${delivery.channel}-${delivery.updatedAtMillis}`)}
            {@const updatedAt = new Date(delivery.updatedAtMillis)}
            <article class="discord-delivery">
              <div class="discord-delivery-heading">
                <strong>{delivery.operation} · {delivery.channel}</strong>
                <span class={`delivery-status delivery-status-${delivery.status}`}>{delivery.status}</span>
              </div>
              <time class="muted" datetime={Number.isNaN(updatedAt.getTime()) ? undefined : updatedAt.toISOString()}>
                {Number.isNaN(updatedAt.getTime()) ? "—" : updatedAt.toLocaleString()}
              </time>
              <p class="muted">{delivery.attemptCount} attempt(s)</p>
              <ol class="discord-delivery-history">
                {#each delivery.attemptHistory || [] as attempt, index (`${index}-${attempt}`)}<li>{attempt}</li>{/each}
              </ol>
              {#if delivery.diagnostic}<p class="delivery-diagnostic">{delivery.diagnostic}</p>{/if}
            </article>
          {/each}
        {:else if deliveryStatus.startsWith("Showing")}
          <p class="empty-state">No webhook deliveries recorded.</p>
        {/if}
      </div>
    </Panel>
    <Panel title="Discord diagnostics" titleId="discord-diagnostics-title" panelClass="status-panel">
      {#snippet headingDetails()}
        <p class="muted">Recent permission and integration warnings with setup guidance.</p>
      {/snippet}
      <div id="discord-diagnostics" class="discord-diagnostic-list" aria-live="polite">
        {#if discordDiagnostics.length}
          {#each [...discordDiagnostics].reverse() as diagnostic (`${diagnostic.occurredAtMillis}-${diagnostic.message}`)}
            {@const occurredAt = new Date(diagnostic.occurredAtMillis)}
            <article class="discord-diagnostic">
              <time class="muted" datetime={Number.isNaN(occurredAt.getTime()) ? undefined : occurredAt.toISOString()}>
                {Number.isNaN(occurredAt.getTime()) ? "—" : occurredAt.toLocaleString()}
              </time>
              <p>{diagnostic.message}</p>
            </article>
          {/each}
        {:else if deliveryStatus.startsWith("Showing")}
          <p class="empty-state">No Discord warnings recorded.</p>
        {/if}
      </div>
    </Panel>
  </div>
</Page>