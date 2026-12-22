<script lang="ts">
  import { onMount } from "svelte";
  import DateRangeFields from "../components/DateRangeFields.svelte";
  import DataTable from "../components/DataTable.svelte";
  import FilterField from "../components/FilterField.svelte";
  import InfoTooltip from "../components/InfoTooltip.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active, statistics, status } = $props<{
    active: boolean;
    statistics: any;
    status: string;
  }>();
  let range = $state("all");
  let startDate = $state("");
  let endDate = $state("");
  let serverId = $state("");
  let userId = $state("");
  let activeTab = $state("overview");
  let leaderboardSortColumn = $state("totalPlaytimeMillis");
  let leaderboardSortDirection = $state("desc");
  const hasUserFilter = $derived(Boolean(userId));
  const activePlayerState = $derived(statistics?.activePlayerState);
  const leaderboardColumns = [
    { key: "nickname", label: "User" },
    { key: "totalPlaytimeMillis", label: "Total Playtime" },
    { key: "sessionCount", label: "Amount of Sessions" },
    { key: "dailyAverageMillis", label: "Daily Average" },
    { key: "dedicationPercent", label: "Dedication" }
  ];
  const sortedLeaderboard = $derived.by(() => {
    const players = [...(statistics?.leaderboard || [])];
    const direction = leaderboardSortDirection === "asc" ? 1 : -1;
    return players.sort((first, second) => {
      const firstValue = first[leaderboardSortColumn];
      const secondValue = second[leaderboardSortColumn];
      const comparison = leaderboardSortColumn === "nickname"
        ? String(firstValue || "").localeCompare(String(secondValue || ""), undefined, { sensitivity: "base" })
        : Number(firstValue || 0) - Number(secondValue || 0);
      return comparison * direction;
    });
  });
  const summaryCards = $derived.by(() => {
    if (!statistics) return [];
    const live = statistics.live;
    return [
      ["Players online", formatNumber(live.playersNow)],
      ["Connected game servers", formatNumber(live.connectedGameServers), hasUserFilter],
      ["Peak · 24 hours", formatNumber(statistics.dailyPeak)],
      ["Peak · 7 days", formatNumber(statistics.weeklyPeak)],
      ["Unique players", formatNumber(statistics.uniquePlayers), hasUserFilter],
      ["First recorded", formatNumber(statistics.firstTimePlayers)],
      ["Returning", formatNumber(statistics.returningPlayers)],
      ["Play time", formatDuration(statistics.totalPlaytimeMillis)],
      ["Average session", formatDuration(statistics.averageSessionMillis)],
      ["Median session", formatDuration(statistics.medianSessionMillis)]
    ];
  });
  const chart = $derived.by(() => {
    const points = statistics?.activity || [];
    const plotLeft = 52;
    const plotRight = 908;
    const plotTop = 34;
    const plotBottom = 294;
    const maxPlayers = Math.max(1, ...points.map(point => point.activePlayers));
    const maxJoins = Math.max(1, ...points.map(point => point.joins));
    const x = index => points.length === 1 ? (plotLeft + plotRight) / 2
      : plotLeft + index / (points.length - 1) * (plotRight - plotLeft);
    return {
      points,
      ticks: [0, 1, 2, 3, 4].map(tick => ({
        y: plotBottom - tick / 4 * (plotBottom - plotTop),
        players: formatNumber(Math.round(maxPlayers * tick / 4)),
        joins: formatNumber(Math.round(maxJoins * tick / 4))
      })),
      playerLine: points.map((point, index) => `${x(index)},${plotBottom - point.activePlayers / maxPlayers * (plotBottom - plotTop)}`).join(" "),
      joinLine: points.map((point, index) => `${x(index)},${plotBottom - point.joins / maxJoins * (plotBottom - plotTop)}`).join(" "),
      xForIndex: x,
      plotBottom,
      plotTop,
      maxPlayers,
      maxJoins
    };
  });

  onMount(() => {
    const onOpenPlayer = event => userId = event.detail.playerId || "";
    document.addEventListener("baseline-admin-statistics-open-player", onOpenPlayer);
    return () => document.removeEventListener("baseline-admin-statistics-open-player", onOpenPlayer);
  });

  $effect(() => {
    if (!active) return;
    document.dispatchEvent(new CustomEvent("baseline-admin-statistics-filter-change", {
      detail: { range, startDate, endDate, serverId, userId }
    }));
  });

  function formatNumber(value: number) {
    return new Intl.NumberFormat().format(value || 0);
  }

  function formatDuration(milliseconds: number) {
    const totalMinutes = Math.floor((milliseconds || 0) / 60_000);
    const days = Math.floor(totalMinutes / 1440);
    const hours = Math.floor(totalMinutes % 1440 / 60);
    const minutes = totalMinutes % 60;
    if (days) return `${days}d ${hours}h`;
    if (hours) return `${hours}h ${minutes}m`;
    return `${minutes}m`;
  }

  function formatTimestamp(milliseconds: number) {
    return `${new Date(milliseconds).toLocaleString(undefined, { timeZone: "UTC" })} UTC`;
  }

  function formatPercentage(value: number) {
    return `${new Intl.NumberFormat(undefined, { maximumFractionDigits: 1 }).format(value || 0)}%`;
  }

  function selectTab(tab: "overview" | "leaderboard") {
    activeTab = tab;
  }

  function handleTabKeydown(event: KeyboardEvent, currentTab: "overview" | "leaderboard") {
    if (event.key !== "ArrowLeft" && event.key !== "ArrowRight") return;
    event.preventDefault();
    const nextTab = currentTab === "overview" ? "leaderboard" : "overview";
    selectTab(nextTab);
    document.getElementById(`statistics-${nextTab}-tab`)?.focus();
  }

  function sortLeaderboard(column: string) {
    if (leaderboardSortColumn === column) {
      leaderboardSortDirection = leaderboardSortDirection === "asc" ? "desc" : "asc";
      return;
    }
    leaderboardSortColumn = column;
    leaderboardSortDirection = column === "nickname" ? "asc" : "desc";
  }

  function updateDateRange(filters: { range: string; startDate: string; endDate: string }) {
    range = filters.range;
    startDate = filters.startDate;
    endDate = filters.endDate;
  }

  function clearFilters() {
    range = "all";
    startDate = "";
    endDate = "";
    serverId = "";
    userId = "";
  }

  function refresh() {
    document.dispatchEvent(new Event("baseline-admin-statistics-refresh"));
  }
</script>

<Page viewId="view-statistics" title="Player Stats" {active}>
  <form id="statistics-filter" class="statistics-filter page-filter-panel" onsubmit={(event) => event.preventDefault()}>
    <DateRangeFields idPrefix="statistics" {range} {startDate} {endDate} onChange={updateDateRange} />
    <FilterField label="Server" fieldId="statistics-server"><select id="statistics-server" name="serverId" value={serverId} onchange={(event) => serverId = event.currentTarget.value}>
      <option value="">All servers</option>{#each statistics?.serverOptions || [] as server (server.serverId)}<option value={server.serverId}>{server.name}</option>{/each}
    </select></FilterField>
    <FilterField label="Player" fieldId="statistics-user"><select id="statistics-user" name="userId" value={userId} onchange={(event) => userId = event.currentTarget.value}>
      <option value="">All players</option>{#each statistics?.userOptions || [] as user (user.userId)}<option value={user.userId}>{user.label}</option>{/each}
    </select></FilterField>
    <button type="button" class="quiet-button" data-clear-filters onclick={clearFilters}>Clear filters</button>
    <button id="refresh-statistics" class="quiet-button" type="button" onclick={refresh}>Refresh</button>
    <InfoTooltip label="Player Stats privacy information" tooltipId="statistics-privacy-tooltip">
      Sessions are keyed by Baseline account; only Minecraft-linked accounts appear in the player filter. All time covers the retained 180-day history, and first-seen counts use that same history. Selecting one player hides general unique-player and chat/relay aggregates. Active-session time is clipped to the selected date range.
    </InfoTooltip>
  </form>
  <p id="statistics-status" class="muted" role="status" aria-live="polite">{status}</p>
  <div class="statistics-tabs" role="tablist" aria-label="Player Stats views">
    <button id="statistics-overview-tab" class="statistics-tab" type="button" role="tab"
            aria-selected={activeTab === "overview"} aria-controls="statistics-overview"
            tabindex={activeTab === "overview" ? 0 : -1} onclick={() => selectTab("overview")}
            onkeydown={(event) => handleTabKeydown(event, "overview")}>Overview</button>
    <button id="statistics-leaderboard-tab" class="statistics-tab" type="button" role="tab"
            aria-selected={activeTab === "leaderboard"} aria-controls="statistics-leaderboard"
            tabindex={activeTab === "leaderboard" ? 0 : -1} onclick={() => selectTab("leaderboard")}
            onkeydown={(event) => handleTabKeydown(event, "leaderboard")}>Leaderboard</button>
  </div>
  <div id="statistics-overview" role="tabpanel" aria-labelledby="statistics-overview-tab"
       tabindex="0" hidden={activeTab !== "overview"}>
  <div id="statistics-summary" class="stats-grid" aria-live="polite">
    {#each summaryCards as card (card[0])}
      <div class="stat" hidden={card[2] || false}><span class="stat-label">{card[0]}</span><strong class="stat-value">{card[1]}</strong></div>
    {/each}
  </div>
  <Panel title="Joins and active players" titleId="statistics-activity-title" panelClass="statistics-chart-card">
    {#snippet headingDetails()}
      <p class="muted">Hourly for periods up to 24 hours; daily for longer periods, UTC.</p>
    {/snippet}
    <div id="statistics-activity" class="activity-chart" aria-label="Player joins and activity by time bucket">
      {#if statistics?.activity?.length}
        <svg class="activity-chart-svg" viewBox="0 0 960 340" role="img" aria-labelledby="statistics-activity-svg-title statistics-activity-svg-description">
          <title id="statistics-activity-svg-title">Joins and active players</title>
          <desc id="statistics-activity-svg-description">{chart.points.map(point => `${point.label}: ${point.activePlayers} active players, ${point.joins} joins`).join("; ")}</desc>
          {#each chart.ticks as tick (tick.y)}
            <line x1="52" x2="908" y1={tick.y} y2={tick.y} class="activity-gridline" />
            <text x="44" y={tick.y + 4} class="activity-axis-label" text-anchor="end">{tick.players}</text>
            <text x="916" y={tick.y + 4} class="activity-axis-label">{tick.joins}</text>
          {/each}
          <polyline points={chart.playerLine} class="activity-line activity-line-players" />
          <polyline points={chart.joinLine} class="activity-line activity-line-joins" />
          {#if chart.points.length === 1}
            {@const point = chart.points[0]}
            <circle cx={chart.xForIndex(0)} cy={chart.plotBottom - point.activePlayers / chart.maxPlayers * (chart.plotBottom - chart.plotTop)} r="4" class="activity-point-marker activity-line-players" />
            <circle cx={chart.xForIndex(0)} cy={chart.plotBottom - point.joins / chart.maxJoins * (chart.plotBottom - chart.plotTop)} r="4" class="activity-point-marker activity-line-joins" />
          {/if}
          {#each [...new Set([0, Math.floor((chart.points.length - 1) / 2), chart.points.length - 1])] as index (index)}
            <text x={chart.xForIndex(index)} y="325" class="activity-axis-label" text-anchor={index === 0 ? "start" : index === chart.points.length - 1 ? "end" : "middle"}>{chart.points[index].label}</text>
          {/each}
        </svg>
        <div class="activity-chart-legend"><span class="activity-legend activity-legend-players">Active players · left axis</span><span class="activity-legend activity-legend-joins">Joins · right axis</span></div>
      {:else if statistics}
        <p class="empty-state">No activity recorded for this period.</p>
      {/if}
    </div>
  </Panel>
  <div class="management-grid statistics-tables">
    <Panel title="Server engagement" titleId="statistics-server-title">
      {#snippet headingDetails()}
        <p class="muted">Unique players, sessions, and play time.</p>
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server</th><th data-general-statistics>Unique</th><th>Sessions</th><th>Play time</th></tr>
        {/snippet}
        <tbody id="statistics-server-engagement">
          {#if statistics?.serverEngagement?.length}
            {#each statistics.serverEngagement as server (server.serverId)}<tr><td>{server.name}</td><td hidden={hasUserFilter}>{formatNumber(server.uniquePlayers)}</td><td>{formatNumber(server.sessions)}</td><td>{formatDuration(server.playtimeMillis)}</td></tr>{/each}
          {:else if statistics}<tr><td colspan={hasUserFilter ? 3 : 4} class="muted">No sessions in this period.</td></tr>{/if}
        </tbody>
      </DataTable>
    </Panel>
    <Panel title="Live players" titleId="statistics-live-title" panelId="statistics-live-card" hidden={hasUserFilter}>
      {#snippet headingDetails()}
        <p class="muted">Player and connected-server counts are separate.</p>
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server</th><th>Players</th><th>Connection</th></tr>
        {/snippet}
        <tbody id="statistics-live-servers">
          {#if statistics?.live?.byServer?.length}
            {#each statistics.live.byServer as server (server.serverId)}<tr><td>{server.name}</td><td>{formatNumber(server.playersNow)}</td><td>{server.connected ? "Connected" : "Offline"}</td></tr>{/each}
          {:else if statistics}<tr><td colspan="3" class="muted">No configured servers.</td></tr>{/if}
        </tbody>
      </DataTable>
    </Panel>
    <Panel title="Active Player State" titleId="statistics-active-player-title" panelId="statistics-active-player-card" hidden={!hasUserFilter}>
      {#snippet headingDetails()}
        <p class="muted">Current session state for the selected player.</p>
      {/snippet}
      <p id="statistics-active-player-state" class="empty-state" role="status" aria-live="polite">
        {#if statistics?.activePlayerState?.active}
          <strong>Active on {activePlayerState.serverName}</strong> for {formatDuration(activePlayerState.durationMillis)} · started <time datetime={new Date(activePlayerState.startedAt).toISOString()}>{new Date(activePlayerState.startedAt).toLocaleString(undefined, { timeZone: "UTC" })} UTC</time>
        {:else if statistics}
          This player does not have an active server session.
        {/if}
      </p>
    </Panel>
    {#if hasUserFilter}
      <Panel title="Player Sessions" titleId="statistics-player-sessions-title"
             panelId="statistics-player-sessions-panel" panelClass="statistics-player-sessions-panel">
        <DataTable tableClass="statistics-player-sessions-table">
          {#snippet header()}
            <tr><th>Server</th><th>Started</th><th>Ended</th><th>Duration</th></tr>
          {/snippet}
          <tbody id="statistics-player-session-rows">
            {#if statistics?.playerSessions?.length}
              {#each statistics.playerSessions as session, index (`${session.serverId}-${session.startedAtMillis}-${index}`)}
                <tr>
                  <td>{session.serverName || session.serverId}</td>
                  <td><time datetime={new Date(session.startedAtMillis).toISOString()}>{formatTimestamp(session.startedAtMillis)}</time></td>
                  <td>{session.endedAtMillis === null
                    ? "Active"
                    : formatTimestamp(session.endedAtMillis)}</td>
                  <td>{formatDuration(session.durationMillis)}</td>
                </tr>
              {/each}
            {:else if statistics}
              <tr><td colspan="4" class="muted">No sessions in this period.</td></tr>
            {/if}
          </tbody>
        </DataTable>
      </Panel>
    {/if}
    <Panel title="Chat and relay volume" titleId="statistics-volume-title" panelId="statistics-chat-volume-card" hidden={hasUserFilter}>
      {#snippet headingDetails()}
        <p class="muted">Counts only; message bodies and private messages are not retained.</p>
      {/snippet}
      <DataTable>
        {#snippet header()}
          <tr><th>Server</th><th>Platform</th><th>Messages</th><th>Fan-out failures</th></tr>
        {/snippet}
        <tbody id="statistics-chat-volume">
          {#if statistics?.chatRelayVolume?.length}
            {#each statistics.chatRelayVolume as entry, index (`${entry.serverId}-${entry.platform}-${index}`)}<tr><td>{entry.serverId}</td><td>{entry.platform}</td><td>{formatNumber(entry.messages)}</td><td>{formatNumber(entry.fanoutFailures)}</td></tr>{/each}
          {:else if statistics}<tr><td colspan="4" class="muted">No chat or relay volume recorded.</td></tr>{/if}
        </tbody>
      </DataTable>
    </Panel>
  </div>
  </div>
  <div id="statistics-leaderboard" role="tabpanel" aria-labelledby="statistics-leaderboard-tab"
       tabindex="0" hidden={activeTab !== "leaderboard"}>
    <Panel title="Leaderboard" titleId="statistics-leaderboard-title">
      {#snippet headingDetails()}
        <p class="muted">Metrics use the selected filters and date range; daily averages and dedication start at each player's earliest matching session in that range.</p>
      {/snippet}
      <DataTable tableClass="statistics-leaderboard-table">
        {#snippet header()}
          <tr>
            {#each leaderboardColumns as column (column.key)}
              <th aria-sort={leaderboardSortColumn === column.key
                ? (leaderboardSortDirection === "asc" ? "ascending" : "descending") : "none"}>
                <button class="table-sort-button" type="button" data-sort-column={column.key}
                        onclick={() => sortLeaderboard(column.key)}>
                  {column.label}<span aria-hidden="true">{leaderboardSortColumn === column.key
                    ? (leaderboardSortDirection === "asc" ? "↑" : "↓") : ""}</span>
                </button>
              </th>
            {/each}
          </tr>
        {/snippet}
        <tbody id="statistics-leaderboard-rows">
          {#if sortedLeaderboard.length}
            {#each sortedLeaderboard as player, index (`${player.nickname}-${index}`)}
              <tr>
                <td>{player.nickname}</td>
                <td>{formatDuration(player.totalPlaytimeMillis)}</td>
                <td>{formatNumber(player.sessionCount)}</td>
                <td>{formatDuration(player.dailyAverageMillis)}</td>
                <td>{formatPercentage(player.dedicationPercent)}</td>
              </tr>
            {/each}
          {:else if statistics}
            <tr><td colspan="5" class="muted">No player sessions match the selected filters and date range.</td></tr>
          {/if}
        </tbody>
      </DataTable>
    </Panel>
  </div>
</Page>