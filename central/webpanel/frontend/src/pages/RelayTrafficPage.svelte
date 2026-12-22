<script lang="ts">
  import FilterField from "../components/FilterField.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active, events, viewerMode } = $props<{
    active: boolean;
    events: any[];
    viewerMode: boolean;
  }>();
  let typeFilter = $state("");
  let serverFilter = $state("");
  let playerFilter = $state("");
  let startFilter = $state("");
  let endFilter = $state("");
  let selectedEventId = $state("");

  const eventTypes = $derived([...new Set(events.map(event => event.type).filter(Boolean))].sort());
  const playerOptions = $derived([...new Set(events.flatMap(playerFilterValues))].sort((first, second) => first.localeCompare(second)));
  const filteredEvents = $derived(events.filter(matchesFilters));
  const groups = $derived(groupEvents(filteredEvents));
  const selectedEvent = $derived(events.find(event => event.baselineRelayId === selectedEventId));
  const selectedGroup = $derived(groups.find(group => group.events.some(event => event.baselineRelayId === selectedEventId)));
  const status = $derived.by(() => {
    if (!events.length) return "Waiting for relay messages…";
    if (!filteredEvents.length) return `Showing 0 of ${events.length} recent relay messages.`;
    if (filteredEvents.length !== events.length) return `Showing ${filteredEvents.length} of ${events.length} recent relay messages in ${groups.length} entries.`;
    if (groups.length !== filteredEvents.length) return `Showing ${events.length} recent relay messages in ${groups.length} entries; consecutive messages with the same type and source are grouped.`;
    return `Showing ${events.length} recent relay message${events.length === 1 ? "" : "s"}.`;
  });

  $effect(() => {
    if (selectedEventId && !filteredEvents.some(event => event.baselineRelayId === selectedEventId)) selectedEventId = "";
    if (viewerMode && selectedEventId) selectedEventId = "";
  });

  function playerFilterValues(event: any) {
    const values = new Set<string>();
    const playerContainerKeys = new Set(["player", "players", "user", "users"]);
    const playerIdentityKeys = new Set(["minecraftuuid", "nickname", "playerid", "playername", "playeruuid", "username"]);
    const playerIdKeys = new Set(["id", "uuid"]);
    const collectValues = (value: any, parentKey = "") => {
      if (Array.isArray(value)) {
        value.forEach(item => collectValues(item, parentKey));
        return;
      }
      if (!value || typeof value !== "object") return;
      Object.entries(value).forEach(([key, nestedValue]) => {
        const normalizedKey = key.toLowerCase().replace(/[-_]/g, "");
        const isPlayerIdentity = playerIdentityKeys.has(normalizedKey)
          || (playerIdKeys.has(normalizedKey) && playerContainerKeys.has(parentKey))
          || playerContainerKeys.has(normalizedKey);
        if (isPlayerIdentity && typeof nestedValue === "string" && nestedValue.trim()) values.add(nestedValue.trim());
        collectValues(nestedValue, normalizedKey);
      });
    };
    collectValues(event.data);
    return [...values];
  }

  function matchesFilters(event: any) {
    if (typeFilter && event.type !== typeFilter) return false;
    const eventData = JSON.stringify(event.data ?? {}).toLowerCase();
    const selectedServer = serverFilter.trim().toLowerCase();
    if (selectedServer && !`${event.source ?? ""} ${eventData}`.toLowerCase().includes(selectedServer)) return false;
    const selectedPlayer = playerFilter.trim().toLowerCase();
    if (selectedPlayer && !eventData.includes(selectedPlayer)) return false;
    const timestamp = Date.parse(event.timestamp);
    if (startFilter) {
      const start = Date.parse(startFilter);
      if (!Number.isFinite(timestamp) || !Number.isFinite(start) || timestamp < start) return false;
    }
    if (endFilter) {
      const end = Date.parse(endFilter);
      if (!Number.isFinite(timestamp) || !Number.isFinite(end) || timestamp >= end + 60_000) return false;
    }
    return true;
  }

  function groupEvents(orderedEvents: any[]) {
    const result: any[] = [];
    for (const event of orderedEvents) {
      const signature = JSON.stringify({ type: event.type ?? null, source: event.source ?? null });
      const previousGroup = result.at(-1);
      if (previousGroup?.signature === signature) previousGroup.events.push(event);
      else result.push({ signature, events: [event] });
    }
    return result;
  }

  function groupDirection(groupEvents: any[]) {
    const direction = groupEvents[0].direction;
    return groupEvents.every(event => event.direction === direction) ? direction : "Mixed";
  }

  function selectEvent(event: any) {
    selectedEventId = event.baselineRelayId;
  }

  function clearFilters() {
    typeFilter = "";
    serverFilter = "";
    playerFilter = "";
    startFilter = "";
    endFilter = "";
  }
</script>

<Page viewId="view-traffic" title="Relay Traffic" {active}>
  <div class="relay-traffic-layout">
    <Panel title="Messages" titleId="relay-traffic-list-title">
      {#snippet headingDetails()}
        <p id="relay-traffic-status" class="muted" role="status" aria-live="polite">{status}</p><p class="muted">Most recent messages appear first.</p>
      {/snippet}
      <form id="relay-traffic-filter" class="traffic-filter" aria-label="Filter relay traffic" onreset={(event) => { event.preventDefault(); clearFilters(); }}>
        <FilterField label="Event type" fieldId="relay-traffic-type-filter"><select id="relay-traffic-type-filter" value={typeFilter} onchange={(event) => typeFilter = event.currentTarget.value}><option value="">All event types</option>{#each eventTypes as type (type)}<option value={type}>{type}</option>{/each}</select></FilterField>
        <FilterField label="Server" fieldId="relay-traffic-server-filter"><select id="relay-traffic-server-filter" value={serverFilter} onchange={(event) => serverFilter = event.currentTarget.value}><option value="">All servers</option>{#each [...new Set(events.map(event => event.source).filter(Boolean))].sort() as server (server)}<option value={server}>{server}</option>{/each}</select></FilterField>
        <FilterField label="Player" fieldId="relay-traffic-player-filter"><select id="relay-traffic-player-filter" value={playerFilter} onchange={(event) => playerFilter = event.currentTarget.value}><option value="">All players</option>{#each playerOptions as player (player)}<option value={player}>{player}</option>{/each}</select></FilterField>
        <FilterField label="From" fieldId="relay-traffic-start-filter"><input id="relay-traffic-start-filter" type="datetime-local" value={startFilter} onchange={(event) => startFilter = event.currentTarget.value}></FilterField>
        <FilterField label="To" fieldId="relay-traffic-end-filter"><input id="relay-traffic-end-filter" type="datetime-local" value={endFilter} min={startFilter || undefined} onchange={(event) => endFilter = event.currentTarget.value}></FilterField>
        <button class="quiet-button" type="reset">Clear filters</button>
      </form>
      <div class="traffic-list-header" aria-hidden="true"><span>Timestamp</span><span>Type</span><span>Direction</span><span>Source</span></div>
      <div id="relay-traffic-list" class="relay-traffic-list" role="list" aria-label="Recent relay messages">
        {#if !events.length}
          <p class="empty-state">Relay messages will appear here as they arrive.</p>
        {:else if !groups.length}
          <p class="empty-state">No relay messages match these filters.</p>
        {:else}
          {#each groups as group (group.events[0].baselineRelayId)}
            {@const event = group.events[0]}
            {@const repeatCount = group.events.length}
            {@const direction = groupDirection(group.events)}
            <div class="traffic-list-item" role="listitem">
              <button class:selected={group.events.some(entry => entry.baselineRelayId === selectedEventId)} class="traffic-entry" type="button"
                      data-traffic-id={event.baselineRelayId}
                      aria-label={`${event.timestamp}, ${event.type}, ${direction}, ${event.source}${repeatCount > 1 ? `, ${repeatCount} consecutive messages with the same type and source` : ""}`}
                      onclick={() => selectEvent(event)}>
                <time class="traffic-timestamp" datetime={event.timestamp || undefined}>{event.timestamp || "Unknown time"}</time>
                <span class="traffic-type">{event.type || "Unknown"}</span>
                <span class="traffic-direction">{direction || "Unknown"}</span>
                <span class="traffic-source">{event.source || "Unknown source"}{#if repeatCount > 1}<span class="traffic-repeat-count">×{repeatCount}</span>{/if}</span>
              </button>
            </div>
          {/each}
        {/if}
      </div>
    </Panel>
    <Panel element="aside" title="Message data" titleId="relay-traffic-details-title" panelClass="relay-traffic-details-panel">
      <p id="relay-traffic-detail-meta" class="muted" role="status">
        {#if selectedEvent}
          {selectedEvent.type} · {selectedEvent.direction} · {selectedEvent.source} · {selectedEvent.timestamp}{#if selectedGroup && selectedGroup.events.length > 1} · {selectedGroup.events.length} consecutive messages with the same type and source{/if}
        {:else}Select a message to inspect its data.{/if}
      </p>
      <pre id="relay-traffic-details" hidden={!selectedEvent}>{selectedEvent ? JSON.stringify(selectedEvent.data, null, 2) : ""}</pre>
    </Panel>
  </div>
</Page>