<script lang="ts">
  import { onMount } from "svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let {
    active,
    overviewData,
    auditEntries,
    viewerMode,
    openView
  } = $props<{
    active: boolean;
    overviewData: any;
    auditEntries: any[];
    viewerMode: boolean;
    openView: (page: string, context?: { serverId?: string; playerUserId?: string }) => void;
  }>();
  let now = $state(Date.now());

  const statistics = $derived(overviewData?.statistics || {});
  const statisticCards = $derived([
    ["Online Players", statistics.onlinePlayers ?? 0],
    ...(statistics.onlineDiscordUsers === undefined ? [] : [["Online Discord Users", statistics.onlineDiscordUsers]]),
    ["Messages (last hour)", statistics.messagesLastHour ?? 0],
    ["Messages (last day)", statistics.messagesLastDay ?? 0],
    ["Packets (last hour)", statistics.packetsLastHour ?? 0],
    ["Packets (last day)", statistics.packetsLastDay ?? 0]
  ]);
  const sortedServers = $derived([...(overviewData?.servers || [])]
    .sort((left, right) => Number(right.online === true) - Number(left.online === true)));
  const chartPoints = $derived.by(() => {
    const points = (overviewData?.activityTrend || []).slice(-61);
    const maximum = Math.max(1, ...points.map(point => point.onlinePlayers));
    return points.map((point, index) => ({
      x: points.length === 1 ? 320 : 26 + index / (points.length - 1) * 588,
      y: 145 - point.onlinePlayers / maximum * 112
    }));
  });

  onMount(() => {
    const timer = window.setInterval(() => now = Date.now(), 1000);
    return () => window.clearInterval(timer);
  });

  function formatPlatformName(platform: string | null | undefined) {
    return platform ? `${platform.charAt(0).toUpperCase()}${platform.slice(1)}` : "Unknown platform";
  }

  function formatUptime(uptimeSeconds: number) {
    if (!Number.isFinite(uptimeSeconds) || uptimeSeconds < 0) return "uptime unavailable";
    const minutes = Math.floor(uptimeSeconds / 60);
    const days = Math.floor(minutes / 1440);
    const hours = Math.floor(minutes % 1440 / 60);
    const remainingMinutes = minutes % 60;
    if (days) return `${days}d ${hours}h uptime`;
    if (hours) return `${hours}h ${remainingMinutes}m uptime`;
    return `${remainingMinutes}m uptime`;
  }

  function isValidTimestamp(timestamp: unknown) {
    return Number.isFinite(timestamp) && !Number.isNaN(new Date(Number(timestamp)).getTime());
  }

  function formatTimeAgo(timestamp: number) {
    const elapsedSeconds = Math.max(0, Math.floor((now - timestamp) / 1000));
    if (elapsedSeconds < 60) return `${elapsedSeconds}s ago`;
    const elapsedMinutes = Math.floor(elapsedSeconds / 60);
    if (elapsedMinutes < 60) return `${elapsedMinutes}m ago`;
    const elapsedHours = Math.floor(elapsedMinutes / 60);
    if (elapsedHours < 24) return `${elapsedHours}h ago`;
    return `${Math.floor(elapsedHours / 24)}d ago`;
  }

  function openPage(event: MouseEvent, page: string, context: { serverId?: string; playerUserId?: string } = {}) {
    event.stopPropagation();
    openView(page, context);
  }

  function formatAuditTarget(target: string | null) {
    if (!target) return "No target details";
    try {
      const values = JSON.parse(target);
      return Object.entries(values).map(([name, value]) => `${name}: ${value}`).join(", ") || "No target details";
    } catch {
      return target;
    }
  }
</script>

<Page viewId="view-overview" title="Overview" {active}>
  <section id="stats" class="stats-grid" aria-label="Live activity statistics">
    {#each statisticCards as [label, value] (label)}
      <div class="stat"><span class="stat-label">{label}</span><strong class="stat-value">{value}</strong></div>
    {/each}
  </section>
  <p class="muted overview-live-note">Traffic totals include activity observed since this central server started.</p>
  <div class="overview-grid">
    <Panel title="Online Players" titleId="overview-players-title">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="statistics" onclick={(event) => openPage(event, "statistics")}>Go to Player Stats page</button>
      {/snippet}
      <div id="overview-players" class="item-list overview-list-scroll overview-player-list" aria-live="polite">
        {#if overviewData?.onlinePlayers?.length}
          {#each overviewData.onlinePlayers as player (player.userId || `${player.name}-${player.serverId}`)}
            <div class="list-row">
              <span class="overview-player-name">
                <strong>{player.name}</strong>
                <button class="overview-goto-button" type="button" data-open-view="statistics"
                        aria-label={`Go to Player Stats page for ${player.name}`}
                        title={`Go to Player Stats page for ${player.name}`}
                        onclick={(event) => openPage(event, "statistics", { playerUserId: player.userId })}>
                  <svg aria-hidden="true" viewBox="0 0 24 24" width="16" height="16"><path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2.25" stroke-linecap="round" stroke-linejoin="round" /></svg>
                </button>
              </span>
              <span>{formatPlatformName(player.platform)} · {player.serverName}</span>
            </div>
          {/each}
        {:else if overviewData}
          <p class="muted">No players are online.</p>
        {/if}
      </div>
    </Panel>
    <Panel title="Recent Player Joins &amp; Leaves" titleId="overview-player-activity-title">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="statistics" onclick={(event) => openPage(event, "statistics")}>Go to Player Stats page</button>
      {/snippet}
      <div id="overview-player-activity" class="overview-player-activity" aria-live="polite">
        {#if overviewData}
          {#if overviewData.recentPlayerActivity?.length}
            {#each overviewData.recentPlayerActivity.slice(0, 20) as event, index (`${event.occurredAtMillis}-${index}`)}
              {@const joined = event.type === "join"}
              {@const occurredAt = new Date(event.occurredAtMillis)}
              <div class="overview-player-activity-entry">
                <div class="overview-player-activity-details">
                  <strong>{event.playerName || "Unknown player"}</strong>
                  <span>{joined ? "joined" : "left"} · {formatPlatformName(event.platform)} · {event.serverName || "Unknown server"}</span>
                </div>
                <time class={joined ? "status online" : "status offline"} datetime={Number.isNaN(occurredAt.getTime()) ? undefined : occurredAt.toISOString()}>
                  {Number.isNaN(occurredAt.getTime()) ? "—" : occurredAt.toLocaleTimeString()}
                </time>
              </div>
            {/each}
          {:else}
            <p class="muted">No recent player joins or leaves.</p>
          {/if}
        {/if}
      </div>
    </Panel>
    <Panel title="Activity Trend" titleId="overview-activity-trend-title" panelClass="overview-trend-panel">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="statistics" onclick={(event) => openPage(event, "statistics")}>Go to Player Stats page</button>
      {/snippet}
      <div id="overview-activity-trend" class="overview-activity-trend" aria-live="polite">
        {#if overviewData}
          {#if chartPoints.length}
            <svg class="overview-trend-chart" viewBox="0 0 640 180" role="img" aria-label="Online player count over the last hour">
              {#each [33, 89, 145] as y}
                <line x1="26" x2="614" y1={y} y2={y} class="overview-trend-gridline" />
              {/each}
              <polyline points={chartPoints.map(point => `${point.x},${point.y}`).join(" ")} class="overview-trend-line" />
              {#each chartPoints as point, index (`${point.x}-${index}`)}
                <circle cx={point.x} cy={point.y} r={chartPoints.length === 1 ? 4 : 2.5} class="overview-trend-point" />
              {/each}
            </svg>
            <div class="overview-trend-range"><span>60 minutes ago</span><span>Now</span></div>
          {:else}
            <p class="muted">Collecting online-player samples.</p>
          {/if}
        {/if}
      </div>
    </Panel>
    <Panel title="Server Capacity &amp; Health" titleId="overview-servers-title">
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="servers" onclick={(event) => openPage(event, "servers")}>Go to Servers page</button>
      {/snippet}
      <div id="overview-servers" class="item-list overview-list-scroll overview-server-list" aria-live="polite">
        {#if overviewData}
          {#if sortedServers.length}
            {#each sortedServers as server (server.id)}
              {@const status = server.health === "healthy" || (server.health == null && server.online)
                ? ["online", "Healthy"] : server.health === "waiting" ? ["", "Awaiting status"] : ["offline", "Offline"]}
              {@const hasCapacity = Number.isFinite(server.playerCount) && Number.isFinite(server.maxPlayers) && server.maxPlayers > 0}
              {@const heartbeat = server.lastHeartbeatAtMillis}
              <div class="overview-server-row">
                <div class="overview-server-heading">
                  <div class="overview-server-name">
                    <strong>{server.name}</strong>
                    <button class="overview-goto-button" type="button" data-open-view="servers" data-server-id={server.id}
                            aria-label={`Go to Servers page for ${server.name}`}
                            title={`Go to Servers page for ${server.name}`}
                            onclick={(event) => openPage(event, "servers", { serverId: server.id })}>
                      <svg aria-hidden="true" viewBox="0 0 24 24" width="16" height="16"><path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2.25" stroke-linecap="round" stroke-linejoin="round" /></svg>
                    </button>
                  </div>
                  <span class={`status ${status[0]}`.trim()}>{status[1]}</span>
                </div>
                <div class="overview-server-capacity">
                  <span class="muted">
                    {#if hasCapacity}
                      {Math.max(0, server.playerCount)} / {Math.max(1, server.maxPlayers)} players · {formatUptime(server.uptimeSeconds)} · Heartbeat:
                    {:else}
                      Capacity unavailable · Heartbeat:
                    {/if}
                    {#if isValidTimestamp(heartbeat)}
                      <time class="muted" datetime={new Date(Number(heartbeat)).toISOString()} data-relative-time={heartbeat}>{formatTimeAgo(Number(heartbeat))}</time>
                    {:else}
                      <time class="muted">Unavailable</time>
                    {/if}
                  </span>
                </div>
              </div>
            {/each}
          {:else}
            <p class="muted">No servers registered.</p>
          {/if}
        {/if}
      </div>
    </Panel>
    <Panel title="Discord Bot" titleId="overview-discord-title" panelId="overview-discord-panel" panelClass="overview-discord-panel" hidden={!overviewData?.discordStatus}>
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="status" onclick={(event) => openPage(event, "status")}>Go to Status page</button>
      {/snippet}
      <div id="overview-discord-status" class="item-list overview-list-scroll overview-discord-list">
        {#if overviewData?.discordStatus}
          {@const discord = overviewData.discordStatus}
          {@const heartbeat = discord.lastHeartbeatAtMillis}
          <div class="list-row"><strong>Bot connection</strong><span class={`status ${discord.connected === true ? "online" : "offline"}`}>{discord.connected === true ? (discord.demo === true ? "Connected (simulated)" : "Connected") : "Disconnected"}</span></div>
          <div class="list-row"><strong>{discord.guildName || "Configured guild"}</strong><span>{discord.onlineUsers === 1 ? "1 online user" : `${discord.onlineUsers ?? 0} online users`}</span></div>
          <div class="list-row"><strong>Last heartbeat</strong>
            {#if isValidTimestamp(heartbeat)}
              <time class="muted" datetime={new Date(Number(heartbeat)).toISOString()} data-relative-time={heartbeat}>{formatTimeAgo(Number(heartbeat))}</time>
            {:else}
              <time class="muted">Unavailable</time>
            {/if}
          </div>
        {/if}
      </div>
    </Panel>
    <Panel title="Recent Audit Log" titleId="overview-audit-title" panelId="overview-audit-panel" viewerHide hidden={viewerMode}>
      {#snippet actions()}
        <button class="quiet-button" type="button" data-open-view="audit" onclick={(event) => openPage(event, "audit")}>Go to Audit Log page</button>
      {/snippet}
      <div id="overview-audit" class="overview-audit-list" aria-live="polite">
        {#if auditEntries.length}
          {#each auditEntries.slice(0, 20) as entry, index (`${entry.id || entry.occurredAt}-${index}`)}
            {@const occurredAt = new Date(entry.occurredAt)}
            <div class="overview-audit-entry">
              <div class="overview-audit-details"><strong>{entry.action || "Unknown action"}</strong><span>{formatAuditTarget(entry.target)}</span></div>
              <div class="overview-audit-meta">
                <time datetime={Number.isNaN(occurredAt.getTime()) ? undefined : occurredAt.toISOString()}>{Number.isNaN(occurredAt.getTime()) ? entry.occurredAt || "—" : occurredAt.toLocaleString()}</time>
                <span class={entry.outcome === "success" ? "status online" : "status offline"}>{entry.outcome === "success" ? "Succeeded" : "Failed"}</span>
              </div>
            </div>
          {/each}
        {:else if overviewData}
          <p class="muted">No administrative actions recorded.</p>
        {:else}
          <p class="muted">Waiting for audit entries…</p>
        {/if}
      </div>
    </Panel>
  </div>
</Page>