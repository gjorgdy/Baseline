import axe from "axe-core";
import { mount, tick, unmount } from "svelte";
import { expect, it, vi } from "vitest";
import App from "../src/App.svelte";

function jsonResponse(body, ok = true) {
  return { ok, json: async () => body };
}

it("[Trait ('TestID', 'VCS-UT-WEB-001')] supports audit and live traffic workflows accessibly", async () => {
  const requests = [];
  let auditEntries = [{
    id: 1,
    occurredAt: "2026-10-01T10:00:00Z",
    action: "<img src=x onerror=alert(1)>",
    target: JSON.stringify({ serverId: "lobby" }),
    outcome: "success",
    operatorIdentity: "unauthenticated",
    sourceAddress: "127.0.0.1"
  }];
  const statistics = {
    range: "7d",
    userId: null,
    dailyPeak: 3,
    weeklyPeak: 4,
    uniquePlayers: 5,
    firstTimePlayers: 2,
    returningPlayers: 3,
    totalPlaytimeMillis: 3_600_000,
    averageSessionMillis: 1_800_000,
    medianSessionMillis: 1_200_000,
    leaderboard: [
      { nickname: "Alex", totalPlaytimeMillis: 3_600_000, sessionCount: 7, dailyAverageMillis: 600_000, dedicationPercent: 10 },
      { nickname: "Sam", totalPlaytimeMillis: 7_200_000, sessionCount: 2, dailyAverageMillis: 1_200_000, dedicationPercent: 20 }
    ],
    live: {
      playersNow: 2,
      connectedGameServers: 1,
      byServer: [{ serverId: "survival", name: "Survival", playersNow: 2, connected: true }]
    },
    activity: [{ bucketStart: Date.now() - 3_600_000, label: "14:00", joins: 2, activePlayers: 3 }],
    activePlayerState: { active: true, serverName: "Survival", startedAt: Date.now() - 3_600_000, durationMillis: 3_600_000 },
    serverEngagement: [{ serverId: "survival", name: "Survival", uniquePlayers: 5, sessions: 7, playtimeMillis: 3_600_000 }],
    chatRelayVolume: [{ serverId: "survival", platform: "Minecraft", messages: 12, fanoutFailures: 1 }],
    serverOptions: [{ serverId: "survival", name: "Survival" }],
    userOptions: [{ userId: "123e4567-e89b-12d3-a456-426614174000", label: "Alex" }]
  };
  const geography = {
    range: "7d",
    locations: [{
      city: "San Jose",
      region: "California",
      country: "United States",
      countryCode: "US",
      latitude: 37.3,
      longitude: -121.9,
      sessionCount: 3,
      playerCount: 2
    }]
  };
  const centralSettings = {
    serverName: "Central",
    serverId: "central",
    webAdminPort: 80,
    websocketPort: 25579,
    webAdminLogo: "./assets/favicon.png",
    centralEnvironmentManaged: {},
    discordEnabled: false,
    discordTokenConfigured: true,
    discordGuildId: "123456789012345678",
    discordAdminUserIds: "234567890123456789",
    discordLogChannelId: "",
    discordStatusCategoryId: "",
    discordEnvironmentManaged: { discordGuildId: true },
    websocketPath: "/baseline"
  };
  const discordDiagnostics = [{
    occurredAtMillis: Date.now(),
    message: "Bot lacks Manage Webhooks; grant the permission in the target channel."
  }];
  const webhookDeliveries = [{
    id: 1,
    submittedAtMillis: Date.now() - 2_000,
    operation: "Chat",
    channel: "survival/general",
    status: "retrying",
    attemptCount: 2,
    attemptHistory: ["Attempt 1 queued", "Attempt 1 failed temporarily; attempt 2 scheduled"],
    updatedAtMillis: Date.now(),
    diagnostic: "Temporary Discord or network failure; retrying automatically."
  }];
  const overviewData = {
    centralServerName: "Test Central",
    centralServerId: "central",
    statistics: {
      onlinePlayers: 4,
      onlineDiscordUsers: 7,
      messagesLastHour: 12,
      messagesLastDay: 50,
      packetsLastHour: 34,
      packetsLastDay: 120
    },
    accounts: [{
      id: "123e4567-e89b-12d3-a456-426614174000",
      nickname: "Alex",
      createdAt: Date.now(),
      links: [
        { platform: "hytale", externalId: "223e4567-e89b-12d3-a456-426614174000", username: "HytaleAlex" },
        { platform: "custom-platform", externalId: "custom-player-id", username: null }
      ],
      roles: []
    }, {
      id: "423e4567-e89b-12d3-a456-426614174000",
      nickname: "Sam",
      createdAt: Date.now(),
      links: [
        { platform: "discord", externalId: "323456789012345678", username: "SamDiscord" },
        { platform: "minecraft", externalId: "523e4567-e89b-12d3-a456-426614174000", username: "SamCraft" },
        { platform: "hytale", externalId: "623e4567-e89b-12d3-a456-426614174000", username: "SamHytale" },
        { platform: "secondary-platform", externalId: "secondary-player-id", username: null }
      ],
      roles: [
        { scope: "global", roleId: "moderator", color: "#ff00ff" },
        { scope: "global", roleId: "builder" },
        { scope: "global", roleId: "support" },
        { scope: "global", roleId: "event-manager" },
        { scope: "global", roleId: "tester" }
      ]
    }],
    servers: [{
      id: "survival",
      name: "Survival",
      profilePictureUrl: "",
      platform: "minecraft",
      online: true,
      liveStatus: {
        uptimeSeconds: 120,
        online_users: ["123e4567-e89b-12d3-a456-426614174000"],
        online_user_details: [{ nickname: "Baseline Alex" }]
      },
      health: "healthy",
      playerCount: 1,
      maxPlayers: 20,
      uptimeSeconds: 120,
      lastHeartbeatAtMillis: 1700000000000,
      whitelistedPlayers: []
    }, {
      id: "hytale",
      name: "Hytale",
      profilePictureUrl: "",
      platform: "hytale",
      online: false,
      health: "offline",
      playerCount: null,
      maxPlayers: null,
      uptimeSeconds: null,
      lastHeartbeatAtMillis: null,
      liveStatus: null,
      whitelistedPlayers: []
    }],
    channels: [
      { serverId: "survival", channelId: "chat", displayName: "Chat", reference: "survival/chat" },
      { serverId: "central", channelId: "announcements", displayName: "Announcements", reference: "central/announcements" }
    ],
    roles: ["*/moderator", "survival/builder"],
    roleDetails: [
      { scope: "*", roleId: "moderator", displayName: "Moderator", color: "#ff00ff", priority: 10 },
      { scope: "survival", roleId: "builder", displayName: "Builder", color: null, priority: 5 }
    ],
    roleParents: [{ childRole: "survival/builder", parentRole: "*/moderator" }],
    discordChannels: [],
    discordRoles: [],
    globalChannel: "central/general",
    onlinePlayers: [
      { name: "Alex", platform: "minecraft", serverId: "survival", serverName: "Survival",
        userId: "123e4567-e89b-12d3-a456-426614174000" },
      { name: "Sam", platform: "hytale", serverId: "hytale", serverName: "Hytale" },
      { name: "Jordan", platform: "minecraft", serverId: "survival", serverName: "Survival" },
      { name: "Casey", platform: "minecraft", serverId: "survival", serverName: "Survival" }
    ],
    recentPlayerActivity: [
      { type: "join", playerName: "Alex", platform: "minecraft", serverName: "Survival", occurredAtMillis: Date.now() },
      { type: "leave", playerName: "Sam", platform: "hytale", serverName: "Hytale", occurredAtMillis: Date.now() - 60_000 }
    ],
    activityTrend: [
      { timestamp: Date.now() - 60_000, onlinePlayers: 2 },
      { timestamp: Date.now(), onlinePlayers: 4 }
    ],
    discordStatus: {
      connected: true, guildName: "Baseline Guild", onlineUsers: 7, lastHeartbeatAtMillis: 1700000000000
    }
  };
  const fetchMock = vi.fn(async (input, options = {}) => {
    const url = String(input);
    requests.push({ url, options });
    if (url === "/api/audit") return jsonResponse(auditEntries);
    if (url === "/api/settings") return jsonResponse(centralSettings);
    if (url === "/api/discord-diagnostics") return jsonResponse(discordDiagnostics);
    if (url === "/api/discord-deliveries") return jsonResponse(webhookDeliveries);
    if (url.startsWith("/api/statistics?")) {
      const selectedUserId = new URL(url, window.location.origin).searchParams.get("userId");
      const currentTime = Date.now();
      return jsonResponse({
        ...statistics,
        userId: selectedUserId,
        ...(selectedUserId ? {
          playerSessions: [{
            serverId: "survival",
            serverName: "Survival",
            startedAtMillis: currentTime - 3_600_000,
            endedAtMillis: currentTime - 1_800_000,
            durationMillis: 1_800_000
          }]
        } : {})
      });
    }
    if (url.startsWith("/api/geography?")) return jsonResponse(geography);
    if (url === "/api/action") {
      const request = JSON.parse(options.body);
      auditEntries = [{
        id: 2,
        occurredAt: "2026-10-01T10:01:00Z",
        action: request.action,
        target: request.action === "central.settings.save" ? "{}" : JSON.stringify(request.fields),
        outcome: "success",
        operatorIdentity: "unauthenticated",
        sourceAddress: "127.0.0.1"
      }, ...auditEntries];
      return jsonResponse({ message: request.action === "central.settings.save"
        ? "Settings saved. Restart the central server for changes to take effect."
        : "Changes saved" });
    }
    if (url === "/api/overview") return jsonResponse(overviewData);
    throw new Error(`Unexpected request: ${url}`);
  });
  vi.stubGlobal("fetch", fetchMock);
  const confirmationMock = vi.fn(() => true);
  vi.stubGlobal("confirm", confirmationMock);

  const eventSources = [];
  vi.stubGlobal("EventSource", class {
    constructor(url) {
      this.url = url;
      this.listeners = new Map();
      eventSources.push(this);
    }

    addEventListener(eventName, listener) {
      const listeners = this.listeners.get(eventName) || [];
      listeners.push(listener);
      this.listeners.set(eventName, listeners);
    }

    close() {
      this.closed = true;
    }

    emit(eventName, data) {
      for (const listener of this.listeners.get(eventName) || []) {
        listener({ data: JSON.stringify(data) });
      }
    }
  });

  const intervalCalls = [];
  const intervalSpy = vi.spyOn(window, "setInterval").mockImplementation((callback, delay) => {
    intervalCalls.push({ callback, delay });
    return intervalCalls.length;
  });
  document.head.replaceChildren(
    Object.assign(document.createElement("link"), { id: "theme-stylesheet" }),
    Object.assign(document.createElement("meta"), { name: "csrf-token", content: "test-csrf-token" }),
    Object.assign(document.createElement("meta"), { name: "baseline-server-name", content: "Test Central" })
  );
  const target = document.createElement("div");
  document.body.replaceChildren(target);
  window.history.replaceState({}, "", "/");
  const component = mount(App, { target });

  try {
    expect(target.querySelector(".server-details-panel").hidden).toBe(true);
    await vi.waitFor(() => expect(eventSources).toHaveLength(1));
    const clearableControls = target.querySelectorAll('input[type="search"], [data-filter-clear]');
    expect(clearableControls.length).toBeGreaterThan(0);
    clearableControls.forEach(control => {
      expect(control.parentElement.matches(".filter-control-with-clear")).toBe(true);
      expect(control.parentElement.querySelector(".filter-clear-button").getAttribute("aria-label"))
        .toMatch(/^Clear /);
    });
    ["accounts", "roles", "servers", "channels", "discord"].forEach(viewName => {
      const actions = [...target.querySelectorAll(`#view-${viewName} .resource-heading-actions`)];
      expect(actions.length).toBeGreaterThan(0);
      actions.forEach(action => {
        expect(action.querySelector(".filter-control-with-clear .filter-clear-button")).not.toBeNull();
        expect(action.querySelector(":scope > button[data-create-resource]")).not.toBeNull();
      });
    });
    expect(window.location.pathname).toBe("/overview");
    expect(target.querySelector("h1")).toBeNull();
    expect(target.querySelector(".brand-mark").tagName).toBe("IMG");
    expect(target.querySelector(".brand-mark").getAttribute("src")).toBe("./assets/favicon.png");
    expect(target.querySelector(".brand-copy strong").textContent).toBe("Test Central");
    expect(target.querySelector(".brand-copy span").textContent).toBe("Central Server");
    expect(document.title).toBe("Test Central | Overview");
    expect(target.querySelector("#access-role .access-role-full").textContent).toBe("Loopback");
    expect(target.querySelector("#access-role .access-role-abbreviation").textContent).toBe("LB");
    expect(target.querySelector("#access-role").getAttribute("aria-label")).toBe("Loopback permission");
    expect(target.querySelector("#logout-button")).toBeNull();
    expect(target.querySelector("#viewer-mode-toggle")).not.toBeNull();
    const headerStack = target.querySelector(".topbar-stack");
    expect(headerStack).not.toBeNull();
    expect(headerStack.querySelector(".topbar-shell .topbar")).not.toBeNull();
    expect(headerStack.querySelector(".topbar-meta #connection-status")).not.toBeNull();
    expect(target.querySelector(".topbar-meta #access-role")).not.toBeNull();
    expect(target.querySelector(".topbar-meta #viewer-mode-toggle")).not.toBeNull();
    expect(target.querySelector("#viewer-mode-toggle").getAttribute("aria-label")).toBe("Toggle viewer mode");
    expect(target.querySelector("#viewer-mode-toggle svg")).not.toBeNull();
    const tabTitles = {
      overview: "Overview",
      statistics: "Player Stats",
      "world-map": "World Map",
      accounts: "Users",
      links: "Links",
      roles: "Roles",
      servers: "Servers",
      channels: "Channels",
      discord: "Mappings",
      operations: "Operations",
      traffic: "Relay Traffic",
      status: "Status",
      audit: "Audit Log",
      settings: "Settings"
    };
    Object.entries(tabTitles).forEach(([viewName, title]) => {
      const navigationLabel = target.querySelector(`[data-view-target="${viewName}"]`)
        .textContent.replace(/\s*\d+\s*$/, "").trim();
      expect(navigationLabel).toBe(title);
      expect(target.querySelector(`#view-${viewName}`).getAttribute("aria-label")).toBe(title);
      expect(target.querySelector(`#view-${viewName} .view-heading`)).toBeNull();
    });
    expect(target.querySelector('[data-view-target="accounts"]').getAttribute("href")).toBe("/users");
    expect(target.querySelector('[data-view-target="discord"]').getAttribute("href")).toBe("/mappings");
    expect([...target.querySelectorAll("#view-overview .overview-grid > .card h2")]
      .map(heading => heading.textContent)).toEqual([
      "Online Players", "Recent Player Joins & Leaves", "Activity Trend", "Server Capacity & Health",
      "Discord Bot", "Recent Audit Log"
    ]);
    const navigationToggle = target.querySelector("#navigation-toggle");
    expect(navigationToggle.getAttribute("aria-expanded")).toBe("false");
    navigationToggle.click();
    await tick();
    expect(navigationToggle.getAttribute("aria-expanded")).toBe("true");
    expect(target.querySelector(".workspace").classList.contains("navigation-open")).toBe(true);
    target.querySelector('[data-view-target="servers"]').click();
    await tick();
    expect(target.querySelector("#view-servers").getAttribute("aria-hidden")).toBe("false");
    expect(target.querySelector("#view-overview").getAttribute("aria-hidden")).toBe("true");
    expect(target.querySelector<HTMLElement>("#view-overview").inert).toBe(true);
    expect(target.querySelector("#view-overview").hidden).toBe(false);
    expect(window.location.pathname).toBe("/servers");
    expect(document.title).toBe("Test Central | Servers");
    expect(navigationToggle.getAttribute("aria-expanded")).toBe("false");
    expect(target.querySelector(".workspace").classList.contains("navigation-open")).toBe(false);
    expect([...target.querySelectorAll("table")].every(table => table.parentElement.matches(".table-scroll"))).toBe(true);
    target.querySelector('[data-view-target="accounts"]').click();
    await tick();
    expect(window.location.pathname).toBe("/users");
    expect(document.title).toBe("Test Central | Users");
    window.history.back();
    await vi.waitFor(() => expect(window.location.pathname).toBe("/servers"));
    expect(target.querySelector("#view-servers").hidden).toBe(false);
    expect(document.title).toBe("Test Central | Servers");
    window.history.forward();
    await vi.waitFor(() => expect(window.location.pathname).toBe("/users"));
    expect(target.querySelector("#view-accounts").hidden).toBe(false);
    expect(document.title).toBe("Test Central | Users");
    target.querySelector('[data-view-target="discord"]').click();
    await tick();
    expect(window.location.pathname).toBe("/mappings");
    expect(target.querySelector("#view-discord").hidden).toBe(false);
    expect(document.title).toBe("Test Central | Mappings");
    window.history.replaceState({}, "", "/users");
    window.dispatchEvent(new PopStateEvent("popstate"));
    await tick();
    expect(target.querySelector("#view-accounts").hidden).toBe(false);
    window.history.replaceState({}, "", "/mappings");
    window.dispatchEvent(new PopStateEvent("popstate"));
    await tick();
    expect(target.querySelector("#view-discord").hidden).toBe(false);
    window.history.replaceState({}, "", "/accounts");
    window.dispatchEvent(new PopStateEvent("popstate"));
    await tick();
    expect(window.location.pathname).toBe("/users");
    window.history.replaceState({}, "", "/discord");
    window.dispatchEvent(new PopStateEvent("popstate"));
    await tick();
    expect(window.location.pathname).toBe("/mappings");
    eventSources[0].emit("overview", overviewData);
    await vi.waitFor(() => expect(target.querySelector("#stats").textContent).toContain("Online Players"));
    const overviewStatLabels = [...target.querySelectorAll("#stats .stat-label")].map(label => label.textContent);
    expect(overviewStatLabels).toEqual([
      "Online Players", "Online Discord Users", "Messages (last hour)", "Messages (last day)",
      "Packets (last hour)", "Packets (last day)"
    ]);
    expect(target.querySelector("#stats").textContent).toContain("4");
    expect(target.querySelector("#stats").textContent).not.toContain("Registered");
    expect(target.querySelector(".server-details-panel").hidden).toBe(true);
    expect(target.querySelector("#server-details-empty").hidden).toBe(false);
    expect(target.querySelector("#server-details-content").hidden).toBe(true);
    const overviewServers = target.querySelectorAll("#overview-servers .overview-server-row");
    expect(overviewServers).toHaveLength(2);
    expect(overviewServers[0].textContent).toContain("1 / 20 players");
    expect(overviewServers[0].querySelector(".overview-capacity-bar")).toBeNull();
    expect(overviewServers[0].textContent).toContain("Heartbeat:");
    expect(overviewServers[0].querySelector(".overview-server-capacity").children).toHaveLength(1);
    expect(overviewServers[0].querySelector(".overview-server-capacity time").textContent)
      .toMatch(/^\d+[smhd] ago$/);
    expect(overviewServers[0].querySelector(".overview-server-capacity time").dateTime)
      .toBe("2023-11-14T22:13:20.000Z");
    expect(overviewServers[0].querySelector(".status.online").textContent).toBe("Healthy");
    expect(overviewServers[1].querySelector(".status.offline").textContent).toBe("Offline");
    expect(overviewServers[1].textContent).toContain("Capacity unavailable · Heartbeat: Unavailable");
    eventSources[0].emit("overview", { ...overviewData, servers: [...overviewData.servers].reverse() });
    await tick();
    expect([...target.querySelectorAll("#overview-servers .overview-server-row strong")]
      .map(serverName => serverName.textContent)).toEqual(["Survival", "Hytale"]);
    eventSources[0].emit("overview", overviewData);
    await tick();
    expect(target.querySelectorAll("#overview-players .list-row")).toHaveLength(4);
    expect(target.querySelector("#overview-players").classList.contains("overview-player-list")).toBe(true);
    expect(target.querySelector("#overview-servers").classList.contains("overview-server-list")).toBe(true);
    expect(target.querySelector("#overview-players").textContent).toContain("Alex");
    expect(target.querySelectorAll("#overview-players .overview-goto-button")).toHaveLength(4);
    expect(target.querySelector("#overview-player-activity").textContent).toContain("Alex");
    expect(target.querySelector("#overview-player-activity").textContent).toContain("joined");
    expect(target.querySelector("#overview-player-activity").textContent).toContain("left");
    expect(target.querySelector("#overview-activity-trend svg")).not.toBeNull();
    expect(target.querySelector("#overview-activity-trend polyline").getAttribute("points")).not.toBe("");
    const activityTrendPanel = target.querySelector("#overview-activity-trend").closest(".card");
    expect(activityTrendPanel.classList.contains("overview-trend-panel")).toBe(true);
    expect(activityTrendPanel.querySelector(".card-heading p")).toBeNull();
    expect([...target.querySelectorAll("#view-overview .card-heading [data-open-view]")]
      .map(button => button.textContent)).toEqual([
      "Go to Player Stats page", "Go to Player Stats page", "Go to Player Stats page",
      "Go to Servers page", "Go to Status page", "Go to Audit Log page"
    ]);
    target.querySelector('[data-view-target="overview"]').click();
    await tick();
    expect(target.querySelector<HTMLElement>("#view-overview").hidden).toBe(false);
    expect(target.querySelector<HTMLElement>("#view-overview").inert).toBe(false);
    const overviewNavigationRoutes = ["/statistics", "/statistics", "/statistics", "/servers", "/status", "/audit"];
    const overviewNavigationButtons = [...target.querySelectorAll("#view-overview .card-heading [data-open-view]")].slice(1);
    for (const [index, button] of overviewNavigationButtons.entries()) {
      button.click();
      await tick();
      expect(window.location.pathname).toBe(overviewNavigationRoutes[index + 1]);
      target.querySelector('[data-view-target="overview"]').click();
      await tick();
    }
    expect(target.querySelector("#overview-discord-panel").hidden).toBe(false);
    expect(target.querySelector("#overview-discord-status").textContent).toContain("Connected");
    expect(target.querySelector("#overview-discord-status .list-row:last-child strong").textContent)
      .toBe("Last heartbeat");
    const discordHeartbeat = target.querySelector("#overview-discord-status .list-row:last-child time");
    expect(discordHeartbeat.textContent).toMatch(/^\d+[smhd] ago$/);
    expect(discordHeartbeat.classList.contains("muted")).toBe(true);
    expect(discordHeartbeat.dateTime).toBe("2023-11-14T22:13:20.000Z");
    expect(intervalSpy).toHaveBeenCalledWith(expect.any(Function), 1000);
    const heartbeatRefresh = intervalCalls.find(({ delay }) => delay === 1000).callback;
    const currentTime = vi.spyOn(Date, "now").mockReturnValue(1_700_000_001_000);
    heartbeatRefresh();
    await tick();
    expect(target.querySelector(".overview-server-capacity time").textContent).toBe("1s ago");
    expect(discordHeartbeat.textContent).toBe("1s ago");
    currentTime.mockReturnValue(1_700_000_002_000);
    heartbeatRefresh();
    await tick();
    expect(target.querySelector(".overview-server-capacity time").textContent).toBe("2s ago");
    expect(discordHeartbeat.textContent).toBe("2s ago");
    expect(target.querySelector('#overview-discord-panel [data-open-view="status"]')).not.toBeNull();
    expect(target.querySelector("#overview-audit-panel").hidden).toBe(false);
    expect(target.querySelector("#overview-audit-panel .card-heading p")).toBeNull();
    eventSources[0].emit("overview-audit", Array.from({ length: 22 }, (_, index) => ({
      action: index === 0 ? "<img src=x onerror=alert(1)>" : `action-${index}`,
      target: JSON.stringify({ accountId: `account-${index}` }),
      occurredAt: "2026-10-01T10:01:00Z",
      outcome: "success"
    })));
    await tick();
    expect(target.querySelectorAll("#overview-audit .overview-audit-entry")).toHaveLength(20);
    expect(target.querySelector("#overview-audit img")).toBeNull();
    expect(target.querySelector("#overview-audit").textContent).toContain("<img src=x onerror=alert(1)>");
    const withoutDiscord = { ...overviewData, discordStatus: undefined, statistics: { ...overviewData.statistics } };
    delete withoutDiscord.statistics.onlineDiscordUsers;
    eventSources[0].emit("overview", withoutDiscord);
    await tick();
    expect(target.querySelector("#overview-discord-panel").hidden).toBe(true);
    expect([...target.querySelectorAll("#stats .stat-label")].map(label => label.textContent))
      .not.toContain("Online Discord Users");
    eventSources[0].emit("overview", overviewData);
    await tick();
    expect(target.querySelector("#overview-discord-panel").hidden).toBe(false);
    expect(target.querySelector("#servers").textContent).toContain("Minecraft");
    expect(target.querySelector("#servers").textContent).toContain("Hytale");
    const playerGoto = target.querySelector("#overview-players .overview-goto-button");
    expect(playerGoto.getAttribute("aria-label")).toBe("Go to Player Stats page for Alex");
    playerGoto.click();
    expect(window.location.pathname).toBe("/statistics");
    await vi.waitFor(() => expect(requests.some(request => request.url.includes(
      "userId=123e4567-e89b-12d3-a456-426614174000"))).toBe(true));
    expect(target.querySelector("#statistics-user").value).toBe("123e4567-e89b-12d3-a456-426614174000");
    target.querySelector('[data-view-target="overview"]').click();
    const playerName = target.querySelector("#overview-players .overview-player-name");
    expect(playerName).not.toBeNull();
    expect(playerName.children[0].textContent).toBe("Alex");
    expect(playerName.children[1]).toBe(playerGoto);
    expect(playerGoto.classList.contains("quiet-button")).toBe(false);
    expect(playerGoto.classList.contains("small-button")).toBe(false);
    const serverName = target.querySelector('#overview-servers [data-server-id="survival"]')
      .closest(".overview-server-row").querySelector(".overview-server-name");
    const serverGoto = target.querySelector('#overview-servers [data-open-view="servers"][data-server-id="survival"]');
    expect(serverName.children[0].textContent).toBe("Survival");
    expect(serverName.children[1]).toBe(serverGoto);
    expect(serverGoto.querySelector("svg")).not.toBeNull();
    expect(serverGoto.classList.contains("quiet-button")).toBe(false);
    expect(serverGoto.classList.contains("small-button")).toBe(false);
    expect(target.querySelectorAll("#overview-servers .overview-goto-button")).toHaveLength(2);
    serverGoto.click();
    await tick();
    expect(window.location.pathname).toBe("/servers");
    expect(target.querySelector(".server-details-panel").hidden).toBe(false);
    expect(target.querySelector("#server-details-title").textContent).toBe("Survival");
    target.querySelector("[data-close-server-details]").click();
    await tick();
    expect(target.querySelector(".server-details-panel").hidden).toBe(true);
    target.querySelector('[data-view-target="links"]').click();
    expect(target.querySelector("#hytale-account-links").textContent).toContain("HytaleAlex");
    expect(target.querySelector("#hytale-account-links").textContent)
      .toContain("223e4567-e89b-12d3-a456-426614174000");
    expect(target.querySelector("#other-platform-account-links").textContent)
      .toContain("custom-platform");
    expect(target.querySelector("#other-platform-account-links").textContent)
      .toContain("custom-player-id");
    expect(target.querySelector("#other-platform-account-links").textContent).toContain("Alex");
    const linkPanels = [...target.querySelectorAll("#view-links details.link-panel")];
    expect(linkPanels).toHaveLength(4);
    for (const panel of linkPanels) {
      const summary = panel.querySelector("summary");
      expect(summary.querySelector(".heading-actions input[data-table-search]")).not.toBeNull();
      expect(summary.querySelector(".filter-control-with-clear > input[data-table-search]")).not.toBeNull();
      expect(summary.querySelector(".filter-clear-button")).not.toBeNull();
      expect(summary.querySelector(".heading-actions button[data-create-resource]")).not.toBeNull();
      expect(panel.querySelector(".link-panel-content .heading-actions")).toBeNull();
    }
    const linkTableHeaders = {
      "discord-account-links": ["User", "Discord username", "Discord user ID", "Actions"],
      "minecraft-account-links": ["User", "Minecraft username", "Minecraft UUID", "Actions"],
      "hytale-account-links": ["User", "Hytale username", "Hytale UUID", "Actions"],
      "other-platform-account-links": ["User", "Platform", "External ID", "Actions"]
    };
    for (const [tableId, expectedHeaders] of Object.entries(linkTableHeaders)) {
      const actualHeaders = [...target.querySelector(`#${tableId}`).closest("table").tHead.rows[0].cells]
        .map(header => header.textContent.trim());
      expect(actualHeaders).toEqual(expectedHeaders);
    }
    expect(target.querySelector("#view-links .link-user-filter-card")).toBeNull();
    expect(target.querySelector("#link-user-search")).toBeNull();
    const userFilter = target.querySelector("#link-user-filter");
    const userFilterControl = userFilter.closest(".link-user-filter-control");
    expect(userFilterControl.classList.contains("page-filter-panel")).toBe(true);
    expect(userFilterControl.firstElementChild.tagName).toBe("LABEL");
    expect([...userFilter.options].map(option => option.value)).toEqual([
      "", "123e4567-e89b-12d3-a456-426614174000", "423e4567-e89b-12d3-a456-426614174000"
    ]);
    expect(userFilter.parentElement.classList.contains("filter-control-with-clear")).toBe(true);
    const clearUserFilter = userFilter.parentElement.querySelector(".filter-clear-button");
    const samAccountId = "423e4567-e89b-12d3-a456-426614174000";
    const alexAccountId = "123e4567-e89b-12d3-a456-426614174000";
    const linkRowCounts = Object.fromEntries(Object.keys(linkTableHeaders).map(tableId => [
      tableId, target.querySelectorAll(`#${tableId} tr[data-account-id]`).length
    ]));
    userFilter.value = "423e4567-e89b-12d3-a456-426614174000";
    userFilter.dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    for (const tableId of ["discord-account-links", "minecraft-account-links", "hytale-account-links",
      "other-platform-account-links"]) {
      const visibleAccountRows = [...target.querySelectorAll(`#${tableId} tr`)]
        .filter(row => row.dataset.accountId && !row.hidden);
      expect(visibleAccountRows).toHaveLength(1);
      expect(visibleAccountRows[0].dataset.accountId).toBe("423e4567-e89b-12d3-a456-426614174000");
    }
    clearUserFilter.click();
    await tick();
    expect(userFilter.value).toBe("");
    for (const tableId of ["discord-account-links", "minecraft-account-links", "hytale-account-links",
      "other-platform-account-links"]) {
      expect([...target.querySelectorAll(`#${tableId} tr[data-account-id]:not([hidden])`)])
        .toHaveLength(linkRowCounts[tableId]);
    }
    const discordSearch = target.querySelector('[data-table-search="#discord-account-links"]');
    discordSearch.value = "missing user";
    discordSearch.dispatchEvent(new Event("input", { bubbles: true }));
    await tick();
    expect(target.querySelector(`#discord-account-links tr[data-account-id="${samAccountId}"]`)).toBeNull();
    discordSearch.parentElement.querySelector(".filter-clear-button").click();
    await tick();
    expect(discordSearch.value).toBe("");
    expect([...target.querySelectorAll("#discord-account-links tr[data-account-id]:not([hidden])")])
      .toHaveLength(linkRowCounts["discord-account-links"]);
    const samDiscordRow = target.querySelector(`#discord-account-links tr[data-account-id="${samAccountId}"]`);
    const samUserCell = samDiscordRow.cells[0];
    const samNickname = samUserCell.querySelector(".link-account-nickname");
    expect(samNickname.textContent).toBe("Sam");
    expect(samNickname.title).toBe(samAccountId);
    expect(samUserCell.querySelector("a")).toBeNull();
    samUserCell.querySelector("[data-link-filter-account-id]").click();
    await tick();
    expect(userFilter.value).toBe(samAccountId);
    for (const tableId of Object.keys(linkTableHeaders)) {
      const visibleAccountRows = [...target.querySelectorAll(`#${tableId} tr`)]
        .filter(row => row.dataset.accountId && !row.hidden);
      expect(visibleAccountRows).toHaveLength(1);
      expect(visibleAccountRows[0].dataset.accountId).toBe(samAccountId);
    }
    userFilter.value = "";
    userFilter.dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    expect([...target.querySelectorAll("#view-accounts thead th")].map(header => header.textContent.trim()))
      .toEqual(["Account ID", "Nickname", "Links", "Roles", "Created", "Actions"]);
    const samUserRow = target.querySelector(`#accounts tr[data-account-id="${samAccountId}"]`);
    const alexUserRow = target.querySelector(`#accounts tr[data-account-id="${alexAccountId}"]`);
    const samNicknameInput = samUserRow.cells[1].querySelector('input[name="nickname"]');
    const samNicknameForm = samUserRow.cells[5].querySelector('form[data-action="account.nickname"]');
    expect(samNicknameInput.getAttribute("form")).toBe(samNicknameForm.id);
    expect(samNicknameForm.querySelector('button[type="submit"]').textContent).toBe("Save");
    expect(samUserRow.cells[2].querySelector(".account-link-count").textContent).toBe("4");
    expect(alexUserRow.cells[2].querySelector(".account-link-count").textContent).toBe("2");
    const linksIcon = samUserRow.cells[2].querySelector("[data-account-view='links'] svg");
    expect(linksIcon.getAttribute("width")).toBe("16");
    expect(linksIcon.getAttribute("height")).toBe("16");
    const linksIconPath = linksIcon.querySelector("path");
    expect(linksIconPath.getAttribute("stroke")).toBe("currentColor");
    expect(linksIconPath.getAttribute("stroke-width")).toBe("2.25");
    const channelRows = [...target.querySelectorAll("#channels tr")];
    expect(channelRows.find(row => row.cells[1]?.textContent === "announcements").cells[0].textContent)
      .toBe("Test Central (central)");
    expect(channelRows.find(row => row.cells[1]?.textContent === "chat").cells[0].textContent)
      .toBe("Survival (survival)");
    target.querySelector('[data-create-resource="channel"]').click();
    await tick();
    const channelScopeOptions = [...target.querySelector('#channels select[name="serverId"]').options];
    expect(channelScopeOptions.map(option => [option.value, option.textContent])).toEqual([
      ["central", "Test Central (central)"],
      ["survival", "Survival (survival)"],
      ["hytale", "Hytale (hytale)"]
    ]);
    target.querySelector('[data-cancel-draft="channel"]').click();
    target.querySelector('[data-create-resource="role"]').click();
    await tick();
    expect([...target.querySelectorAll("#scope-options option")].map(option => [option.value, option.label])).toEqual([
      ["central", "central"], ["survival", "survival"], ["hytale", "hytale"]
    ]);
    target.querySelector('[data-cancel-draft="role"]').click();
    await tick();
    const roleRows = [...target.querySelectorAll("#roles tr")];
    expect(roleRows.map(row => row.cells[0].textContent)).toEqual([
      "Test Central (central)", "Survival (survival)"
    ]);
    expect(roleRows[1].querySelector('select[name="parentRole"] option[value="*/moderator"]').textContent)
      .toBe("*/moderator");
    expect(target.querySelector("#role-hierarchy").textContent)
      .toContain("Test Central (central)/moderator");
    expect(target.querySelector("#role-hierarchy").textContent)
      .toContain("Survival (survival)/builder");
    const roleTreeNames = [...target.querySelectorAll(".role-tree-name")];
    expect(roleTreeNames.find(name => name.textContent === "Moderator").style.color)
      .toBe("rgb(255, 0, 255)");
    expect(roleTreeNames.find(name => name.textContent === "Builder").style.color)
      .toBe("rgb(211, 211, 211)");
    const roleChips = [...samUserRow.querySelectorAll(".role-chip")];
    expect(roleChips[0].style.color).toBe("rgb(255, 0, 255)");
    expect(roleChips[1].style.color).toBe("rgb(211, 211, 211)");
    expect(samUserRow.cells[3].textContent).toContain("global/moderator");
    expect(samUserRow.cells[3].querySelectorAll(".association-chip")).toHaveLength(5);
    const associationRows = [...samUserRow.cells[3].querySelectorAll(".association-row")];
    expect(associationRows.map(row => row.children.length)).toEqual([4, 2]);
    samUserCell.querySelector("[data-account-view='accounts']").click();
    await tick();
    expect(window.location.pathname).toBe("/users");
    expect(window.location.search).toBe(`?user=${samAccountId}&search=Sam`);
    expect(target.querySelector("#account-filter").value).toBe("Sam");
    const visibleUserRows = () => [...target.querySelectorAll("#accounts tr[data-account-id]")]
      .filter(row => !row.hidden);
    expect(visibleUserRows().map(row => row.dataset.accountId)).toEqual([samAccountId]);
    target.querySelector("#account-filter").parentElement.querySelector(".filter-clear-button").click();
    await tick();
    expect(window.location.search).toBe("");
    expect(visibleUserRows().map(row => row.dataset.accountId)).toEqual([alexAccountId, samAccountId]);
    target.querySelector(`#accounts tr[data-account-id="${samAccountId}"] [data-account-view="links"]`).click();
    await tick();
    expect(window.location.pathname).toBe("/links");
    expect(window.location.search).toBe(`?user=${samAccountId}`);
    expect(userFilter.value).toBe(samAccountId);
    clearUserFilter.click();
    await tick();
    expect(window.location.search).toBe("");
    expect(userFilter.value).toBe("");
    for (const tableId of Object.keys(linkTableHeaders)) {
      const visibleAccountRows = [...target.querySelectorAll(`#${tableId} tr`)]
        .filter(row => row.dataset.accountId && !row.hidden);
      expect(visibleAccountRows).toHaveLength(linkRowCounts[tableId]);
    }
    target.querySelector(`#hytale-account-links tr[data-account-id="${alexAccountId}"] [data-account-view='accounts']`).click();
    await tick();
    expect(window.location.pathname).toBe("/users");
    expect(window.location.search).toBe(`?user=${alexAccountId}&search=Alex`);
    expect(target.querySelector("#account-filter").value).toBe("Alex");
    expect(visibleUserRows().map(row => row.dataset.accountId)).toEqual([alexAccountId]);
    target.querySelector(`#accounts tr[data-account-id="${alexAccountId}"] [data-account-view="links"]`).click();
    await tick();
    expect(window.location.pathname).toBe("/links");
    expect(userFilter.value).toBe(alexAccountId);
    target.querySelector('[data-view-target="links"]').click();
    await tick();
    expect(window.location.search).toBe("");
    expect(userFilter.value).toBe("");
    const collapsiblePanel = target.querySelector("#view-links details.link-panel");
    collapsiblePanel.querySelector("summary").click();
    expect(collapsiblePanel.open).toBe(false);
    collapsiblePanel.querySelector("summary").click();
    expect(collapsiblePanel.open).toBe(true);
    target.querySelector("#hytale-account-links .record-action").click();
    await vi.waitFor(() => expect(requests.some(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "account.unlink"
      && JSON.parse(request.options.body).fields.platform === "hytale")).toBe(true));
    target.querySelector('[data-create-resource="account-link-hytale"]').click();
    await tick();
    const hytaleDraft = target.querySelector('#hytale-account-links [data-draft-kind="account-link-hytale"]');
    expect(hytaleDraft.closest("tr").cells).toHaveLength(4);
    hytaleDraft.elements.namedItem("accountId").value = "123e4567-e89b-12d3-a456-426614174000";
    hytaleDraft.elements.namedItem("externalId").value = "323e4567-e89b-12d3-a456-426614174000";
    const confirmationsBeforeReplacement = confirmationMock.mock.calls.length;
    confirmationMock.mockReturnValueOnce(false);
    hytaleDraft.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(confirmationMock).toHaveBeenCalledTimes(confirmationsBeforeReplacement + 1));
    expect(confirmationMock).toHaveBeenLastCalledWith(expect.stringContaining("Hytale"));
    expect(requests.filter(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "account.link")).toHaveLength(0);

    hytaleDraft.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(requests.some(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "account.link"
      && JSON.parse(request.options.body).fields.platform === "hytale"
      && JSON.parse(request.options.body).fields.externalId === "323e4567-e89b-12d3-a456-426614174000")).toBe(true));
    expect(confirmationMock).toHaveBeenCalledTimes(confirmationsBeforeReplacement + 2);
    const linkRequest = requests.find(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "account.link");
    expect(JSON.parse(linkRequest.options.body).fields.confirmReplacement).toBe(true);
    target.querySelector('[data-create-resource="account-link-unofficial"]').click();
    await tick();
    const unofficialDraft = target.querySelector('#other-platform-account-links [data-draft-kind="account-link-unofficial"]');
    expect(unofficialDraft.closest("tr").cells).toHaveLength(4);
    unofficialDraft.elements.namedItem("accountId").value = "423e4567-e89b-12d3-a456-426614174000";
    unofficialDraft.elements.namedItem("platform").value = "ThirdParty";
    unofficialDraft.elements.namedItem("externalId").value = "sam-custom-id";
    expect(unofficialDraft.elements.namedItem("platform").checkValidity()).toBe(false);
    unofficialDraft.elements.namedItem("platform").value = "third-party";
    unofficialDraft.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(requests.some(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "account.link"
      && JSON.parse(request.options.body).fields.platform === "third-party"
      && JSON.parse(request.options.body).fields.externalId === "sam-custom-id")).toBe(true));
    const unofficialLinkRequest = requests.find(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "account.link"
      && JSON.parse(request.options.body).fields.platform === "third-party");
    expect(JSON.parse(unofficialLinkRequest.options.body).fields.accountId)
      .toBe("423e4567-e89b-12d3-a456-426614174000");
    target.querySelector('[data-view-target="operations"]').click();
    const messageForm = target.querySelector('[data-action="chat.say"]');
    const broadcastForm = target.querySelector('[data-action="event.broadcast"]');
    for (const form of [messageForm, broadcastForm]) {
      expect(form.classList.contains("operation-form")).toBe(true);
      expect([...form.elements.namedItem("channel").options].map(option => option.value)).toEqual([
        "central/general", "survival/chat", "central/announcements"
      ]);
    }
    messageForm.elements.namedItem("channel").value = "survival/chat";
    messageForm.elements.namedItem("channel").dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    expect(messageForm.elements.namedItem("channel").value).toBe("survival/chat");
    messageForm.elements.namedItem("message").value = "Hello from admin";
    messageForm.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(messageForm.elements.namedItem("message").value).toBe(""));
    expect(messageForm.elements.namedItem("channel").value).toBe("survival/chat");
    expect(messageForm.elements.namedItem("message").value).toBe("");
    const messageRequest = requests.find(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "chat.say");
    expect(JSON.parse(messageRequest.options.body).fields).toEqual({
      channel: "survival/chat", message: "Hello from admin"
    });
    broadcastForm.elements.namedItem("channel").value = "central/announcements";
    broadcastForm.elements.namedItem("channel").dispatchEvent(new Event("change", { bubbles: true }));
    broadcastForm.elements.namedItem("details").value = "A player joined";
    broadcastForm.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(broadcastForm.elements.namedItem("details").value).toBe(""));
    expect(broadcastForm.elements.namedItem("channel").value).toBe("central/announcements");
    expect(broadcastForm.elements.namedItem("details").value).toBe("");
    const broadcastRequest = requests.find(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "event.broadcast");
    expect(JSON.parse(broadcastRequest.options.body).fields).toEqual({
      type: "join", channel: "central/announcements", details: "A player joined"
    });
    target.querySelector('[data-view-target="servers"]').click();
    const selectSurvivalServer = () => target.querySelector('#servers [data-server-id="survival"]');
    expect(selectSurvivalServer().getAttribute("aria-pressed")).toBe("false");
    selectSurvivalServer().click();
    await tick();
    expect(target.querySelector(".server-details-panel").hidden).toBe(false);
    expect(target.querySelector("#server-details-title").textContent).toBe("Survival");
    expect(target.querySelector("#server-details-content").hidden).toBe(false);
    expect(target.querySelector("#server-online-players").textContent).toContain("Baseline Alex");
    expect(selectSurvivalServer().getAttribute("aria-pressed")).toBe("true");
    selectSurvivalServer().click();
    await tick();
    expect(target.querySelector(".server-details-panel").hidden).toBe(true);
    expect(target.querySelector("#server-details-empty").hidden).toBe(false);
    expect(target.querySelector("#server-details-content").hidden).toBe(true);
    expect(selectSurvivalServer().getAttribute("aria-pressed")).toBe("false");
    selectSurvivalServer().click();
    await tick();
    const closeServerDetails = target.querySelector("[data-close-server-details]");
    expect(closeServerDetails.hidden).toBe(false);
    closeServerDetails.click();
    await tick();
    expect(target.querySelector(".server-details-panel").hidden).toBe(true);
    expect(target.querySelector("#server-details-empty").hidden).toBe(false);
    expect(selectSurvivalServer().getAttribute("aria-pressed")).toBe("false");
    selectSurvivalServer().click();
    await tick();
    const serverNameInput = target.querySelector('#servers input[name="displayName"]');
    serverNameInput.focus();
    serverNameInput.value = "Unsaved display name";
    serverNameInput.dispatchEvent(new Event("input", { bubbles: true }));
    const refreshedOverview = {
      ...overviewData,
      statistics: { ...overviewData.statistics, onlinePlayers: 5 },
      servers: [{
        ...overviewData.servers[0],
        name: "Updated Survival",
        liveStatus: {
          ...overviewData.servers[0].liveStatus,
          online_user_details: [{ nickname: "Updated Baseline Alex" }]
        }
      }]
    };
    eventSources[0].emit("overview", refreshedOverview);
    await vi.waitFor(() => expect(target.querySelector("#server-online-players").textContent)
      .toContain("Updated Baseline Alex"));
    expect(target.querySelector('#servers input[name="displayName"]').value).toBe("Unsaved display name");
    expect(document.activeElement).toBe(target.querySelector('#servers input[name="displayName"]'));
    expect(target.querySelector("#stats").textContent).toContain("5");
    const navigationGroups = [...target.querySelectorAll(".nav-group")];
    expect(navigationGroups.map(group => [...group.querySelectorAll(".nav-button")]
      .map(button => button.dataset.viewTarget))).toEqual([
      ["overview", "statistics", "world-map"],
      ["accounts", "links", "roles", "servers", "channels", "discord"],
      ["operations", "traffic", "status", "audit", "settings"]
    ]);
    target.querySelector('[data-view-target="settings"]').click();
    await tick();
    expect(target.querySelector("#view-settings").hidden).toBe(false);
    await vi.waitFor(() => expect(target.querySelector("#central-server-name").value).toBe("Central"));
    const themePicker = target.querySelector("#theme-picker");
    const themeButton = target.querySelector("#theme-picker-toggle");
    const themeSelect = target.querySelector("#theme-select");
    expect(themePicker.parentElement).toBe(target.querySelector(".topbar-actions"));
    expect(themePicker.previousElementSibling).toBe(target.querySelector("#viewer-mode-toggle"));
    expect(themeButton.getAttribute("aria-label")).toBe("Choose theme");
    expect(themeButton.querySelector("svg")).not.toBeNull();
    expect(themePicker.querySelector("details")).toBeNull();
    Object.defineProperty(themeSelect, "showPicker", { configurable: true, value: vi.fn() });
    themeButton.click();
    expect(themeSelect.showPicker).toHaveBeenCalledOnce();
    expect(target.querySelector("#view-settings #theme-select")).toBeNull();
    expect([...themeSelect.options].map(option => [option.value, option.textContent.trim()])).toEqual([
      ["blade-runner", "Blade Runner"], ["minecraft", "Minecraft"], ["hytale", "Hytale"],
      ["clean", "Clean Light"], ["clean-dark", "Clean Dark"], ["clean-darker", "Clean Darker"],
      ["liquid-glass", "Liquid Glass"]
    ]);
    const settingsForm = target.querySelector("#central-settings-form");
    const discordSettingsForm = target.querySelector("#discord-settings-form");
    const centralServerPanel = settingsForm.querySelector('[aria-labelledby="central-server-settings-title"]');
    const discordPanel = discordSettingsForm.querySelector('[aria-labelledby="discord-settings-title"]');
    expect(target.querySelectorAll("#view-settings .settings-panel")).toHaveLength(2);
    expect(target.querySelectorAll("#view-settings button[type=submit]")).toHaveLength(2);
    expect(settingsForm.querySelector("#central-settings-status").hidden).toBe(true);
    expect(discordSettingsForm.querySelector("#discord-settings-status").hidden).toBe(true);
    expect(centralServerPanel.querySelectorAll(".muted")).toHaveLength(0);
    expect(discordPanel.querySelectorAll(".muted")).toHaveLength(0);
    expect(settingsForm.elements.namedItem("serverName").value).toBe("Central");
    expect(settingsForm.elements.namedItem("serverId").value).toBe("central");
    expect(settingsForm.elements.namedItem("webAdminPort").value).toBe("80");
    expect(settingsForm.elements.namedItem("websocketPort").value).toBe("25579");
    expect(settingsForm.elements.namedItem("webAdminLogo").value).toBe("./assets/favicon.png");
    expect(settingsForm.elements.namedItem("serverName").disabled).toBe(false);
    expect(settingsForm.elements.namedItem("serverId").disabled).toBe(false);
    expect(centralServerPanel.querySelector("#websocket-path")).not.toBeNull();
    expect(discordPanel.querySelector("#discord-enabled")).not.toBeNull();
    expect(discordPanel.querySelector("#discord-optional-settings").hidden).toBe(true);
    expect(discordSettingsForm.elements.namedItem("discordToken").value).toBe("********************");
    expect(discordSettingsForm.elements.namedItem("discordToken").type).toBe("text");
    expect(discordPanel.querySelector("#clear-discord-token").getAttribute("aria-label"))
      .toBe("Clear Discord bot token");
    expect(centralServerPanel.querySelector('[aria-label="Central Server settings information"]')).not.toBeNull();
    expect(discordPanel.querySelector('[aria-label="Discord settings information"]')).not.toBeNull();
    expect(centralServerPanel.querySelector("#central-settings-tooltip").textContent)
      .toContain("restarts the server to apply listener changes");
    expect(discordPanel.querySelector("#discord-settings-tooltip").textContent)
      .toContain("Saving the unchanged mask keeps it");
    expect(target.querySelector("#view-settings #discord-deliveries")).toBeNull();
    expect(target.querySelector("#view-settings #discord-diagnostics")).toBeNull();
    expect(target.querySelector("#view-settings").textContent).not.toContain("Clients connect to");
    expect(target.querySelector("#view-settings").textContent).not.toContain("deployment settings");
    await vi.waitFor(() => expect(target.querySelector("#central-settings-status").textContent).toBe(""));
    target.querySelector('[data-view-target="status"]').click();
    await tick();
    const statusView = target.querySelector("#view-status");
    expect(statusView.hidden).toBe(false);
    await vi.waitFor(() => expect(target.querySelector("#discord-deliveries").textContent)
      .toContain("attempt 2 scheduled"));
    expect(target.querySelector("#discord-deliveries .delivery-status").textContent).toBe("retrying");
    expect(target.querySelector("#discord-diagnostics").textContent).toContain("Manage Webhooks");
    expect(target.querySelector("#discord-deliveries").textContent).not.toContain("message body");
    expect(target.querySelector("#view-status #central-settings-form")).toBeNull();
    expect(discordSettingsForm.elements.namedItem("discordGuildId").value).toBe("123456789012345678");
    expect(discordSettingsForm.elements.namedItem("discordGuildId").disabled).toBe(true);
    expect(discordSettingsForm.elements.namedItem("discordEnabled").disabled).toBe(false);
    expect(target.querySelector("#discord-environment-notice").textContent)
      .toContain("DISCORD_GUILD_ID");
    expect(target.querySelector("#central-environment-notice").textContent)
      .toContain("CENTRAL_SERVER_ID");
    expect(discordSettingsForm.elements.namedItem("discordToken").value).toBe("********************");
    discordSettingsForm.elements.namedItem("discordEnabled").value = "true";
    discordSettingsForm.elements.namedItem("discordEnabled").dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    expect(discordPanel.querySelector("#discord-optional-settings").hidden).toBe(false);
    settingsForm.elements.namedItem("serverName").value = "Updated Central";
    settingsForm.elements.namedItem("websocketPath").value = "/";
    settingsForm.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(requests.some(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "central.settings.save")).toBe(true));
    const settingsAction = requests.find(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "central.settings.save");
    expect(JSON.parse(settingsAction.options.body).fields).toMatchObject({
      serverName: "Updated Central",
      serverId: "central",
      websocketPath: "/",
      webAdminPort: "80",
      websocketPort: "25579",
      webAdminLogo: "./assets/favicon.png"
    });
    expect(JSON.parse(settingsAction.options.body).fields).not.toHaveProperty("discordEnabled");
    expect(JSON.parse(settingsAction.options.body).fields).not.toHaveProperty("discordToken");
    expect(settingsAction.options.headers["X-CSRF-Token"]).toBe("test-csrf-token");
    await vi.waitFor(() => expect(settingsForm.querySelector("#central-settings-status").hidden).toBe(false));

    discordSettingsForm.elements.namedItem("discordToken").value = "********************";
    discordSettingsForm.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(requests.some(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "discord.settings.save")).toBe(true));
    await vi.waitFor(() => expect(discordSettingsForm.querySelector("button[type=submit]").disabled).toBe(false));
    const discordSettingsAction = requests.find(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "discord.settings.save");
    expect(JSON.parse(discordSettingsAction.options.body).fields).toMatchObject({
      discordEnabled: "true",
      discordToken: "********************",
      discordAdminUserIds: "234567890123456789"
    });
    expect(JSON.parse(discordSettingsAction.options.body).fields).not.toHaveProperty("serverName");
    expect(JSON.parse(discordSettingsAction.options.body).fields).not.toHaveProperty("discordGuildId");
    expect(discordSettingsForm.elements.namedItem("discordToken").value).toBe("********************");

    target.querySelector("#clear-discord-token").click();
    await tick();
    expect(discordSettingsForm.elements.namedItem("discordToken").value).toBe("");
    discordSettingsForm.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(requests.filter(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "discord.settings.save")).toHaveLength(2));
    await vi.waitFor(() => expect(discordSettingsForm.querySelector("button[type=submit]").disabled).toBe(false));
    const tokenRemovalAction = requests.filter(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "discord.settings.save")[1];
    expect(JSON.parse(tokenRemovalAction.options.body).fields.discordToken).toBe("");

    discordSettingsForm.elements.namedItem("discordToken").value = "replacement-token";
    discordSettingsForm.elements.namedItem("discordToken").dispatchEvent(new Event("input", { bubbles: true }));
    await tick();
    expect(discordSettingsForm.elements.namedItem("discordToken").type).toBe("password");
    discordSettingsForm.dispatchEvent(new Event("submit", { bubbles: true, cancelable: true }));
    await vi.waitFor(() => expect(requests.filter(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "discord.settings.save")).toHaveLength(3));
    await vi.waitFor(() => expect(discordSettingsForm.querySelector("button[type=submit]").disabled).toBe(false));
    expect(discordSettingsForm.elements.namedItem("discordToken").value).toBe("********************");
    expect(discordSettingsForm.elements.namedItem("discordToken").type).toBe("text");
    expect(target.querySelector("#view-settings").textContent).not.toContain("replacement-token");

    target.querySelector('[data-view-target="traffic"]').click();
    await tick();
    const trafficView = target.querySelector("#view-traffic");
    expect(trafficView.hidden).toBe(false);
    eventSources[0].emit("relay-traffic", {
      id: 3,
      timestamp: "2026-10-01T10:02:01Z",
      direction: "inbound",
      source: "Survival (survival)",
      type: "MESSAGE",
      data: { channel: "general", user: { nickname: "Bob" }, message: "hello relay" }
    });
    eventSources[0].emit("relay-traffic", {
      id: 1,
      timestamp: "2026-10-01T10:02:00Z",
      direction: "inbound",
      source: "Survival (survival)",
      type: "MESSAGE",
      data: { channel: "general", user: { nickname: "Alex" }, message: "hello relay" }
    });
    eventSources[0].emit("relay-traffic", {
      id: 2,
      timestamp: "2026-10-01T10:02:01Z",
      direction: "inbound",
      source: "Survival (survival)",
      type: "MESSAGE",
      data: { channel: "general", user: { nickname: "Alex" }, message: "hello relay" }
    });
    await vi.waitFor(() => expect(target.querySelector("#relay-traffic-list").textContent)
      .toContain("×3"));
    expect(target.querySelectorAll("#relay-traffic-list .traffic-entry")).toHaveLength(1);
    const relayFilter = target.querySelector("#relay-traffic-filter");
    const relayServerFilter = target.querySelector("#relay-traffic-server-filter");
    const relayPlayerFilter = target.querySelector("#relay-traffic-player-filter");
    expect(relayServerFilter.tagName).toBe("SELECT");
    expect(relayPlayerFilter.tagName).toBe("SELECT");
    expect([...relayServerFilter.options].map(option => option.value)).toContain("Survival (survival)");
    expect([...relayPlayerFilter.options].map(option => option.value)).toContain("Alex");
    expect([...relayPlayerFilter.options].map(option => option.value)).toContain("Bob");
    expect(relayFilter.querySelectorAll(".filter-clear-button")).toHaveLength(0);
    expect(relayFilter.querySelector('button[type="reset"]').textContent).toBe("Clear filters");
    const relayTypeFilter = target.querySelector("#relay-traffic-type-filter");
    relayTypeFilter.value = "MESSAGE";
    relayTypeFilter.dispatchEvent(new Event("change", { bubbles: true }));
    relayServerFilter.value = "Survival (survival)";
    relayServerFilter.dispatchEvent(new Event("change", { bubbles: true }));
    relayPlayerFilter.value = "Alex";
    relayPlayerFilter.dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    expect(target.querySelectorAll("#relay-traffic-list .traffic-entry")).toHaveLength(1);
    const eventTimestamp = Date.parse("2026-10-01T10:02:01Z");
    const asLocalDateTime = milliseconds => {
      const localTime = milliseconds - new Date(milliseconds).getTimezoneOffset() * 60_000;
      return new Date(localTime).toISOString().slice(0, 16);
    };
    target.querySelector("#relay-traffic-start-filter").value = asLocalDateTime(eventTimestamp - 60_000);
    target.querySelector("#relay-traffic-end-filter").value = asLocalDateTime(eventTimestamp + 60_000);
    target.querySelector("#relay-traffic-end-filter").dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    expect(target.querySelectorAll("#relay-traffic-list .traffic-entry")).toHaveLength(1);
    relayPlayerFilter.value = "Bob";
    relayPlayerFilter.dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    expect(target.querySelectorAll("#relay-traffic-list .traffic-entry")).toHaveLength(1);
    relayFilter.reset();
    await vi.waitFor(() => expect(target.querySelectorAll("#relay-traffic-list .traffic-entry")).toHaveLength(1));
    expect(relayPlayerFilter.value).toBe("");
    expect(relayServerFilter.value).toBe("");
    expect(target.querySelector("#relay-traffic-type-filter").value).toBe("");
    target.querySelector("#relay-traffic-list button").click();
    await tick();
    expect(target.querySelector("#relay-traffic-details").textContent).toContain('"message": "hello relay"');
    expect(target.querySelector("#relay-traffic-detail-meta").textContent)
      .toContain("3 consecutive messages with the same type and source");
    const trafficAccessibility = await axe.run(trafficView, {
      runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"] },
      rules: { "color-contrast": { enabled: false } }
    });
    expect(trafficAccessibility.violations).toEqual([]);

    target.querySelector('[data-view-target="world-map"]').click();
    await tick();
    const worldMapView = target.querySelector("#view-world-map");
    const worldMapFilter = target.querySelector("#world-map-filter");
    expect(worldMapView.hidden).toBe(false);
    expect(worldMapFilter.classList.contains("page-filter-panel")).toBe(true);
    expect(worldMapFilter.querySelectorAll("[data-clear-filters]")).toHaveLength(1);
    expect(worldMapFilter.querySelector('button[type="submit"]')).toBeNull();
    const worldMapInfoButton = worldMapFilter.querySelector(".filter-info-button");
    expect(worldMapInfoButton.getAttribute("aria-label")).toBe("World Map privacy information");
    expect(worldMapInfoButton.getAttribute("aria-describedby")).toBe("world-map-privacy-tooltip");
    expect(worldMapFilter.querySelector("#world-map-privacy-tooltip").textContent)
      .toContain("raw addresses are never shown");
    expect(worldMapView.querySelector(".world-map-privacy-note")).toBeNull();
    await vi.waitFor(() => expect(target.querySelector("#world-map-locations").textContent).toContain("San Jose"));
    expect(target.querySelectorAll("#world-map-markers circle")).toHaveLength(1);
    expect(target.querySelectorAll("#world-map-svg image").length).toBeGreaterThan(0);
    expect(target.querySelector("#world-map-svg image").getAttribute("href"))
      .toMatch(/^https:\/\/tile\.openstreetmap\.org\/\d+\/\d+\/\d+\.png$/);
    expect(target.querySelector(".world-map-attribution a").textContent).toContain("OpenStreetMap contributors");
    expect(target.querySelector("#world-map-locations").textContent).toContain("3 sessions");
    const geographyRequest = requests.find(request => request.url.startsWith("/api/geography?"));
    expect(geographyRequest.url).toContain("range=7d");
    const worldMapRange = target.querySelector("#world-map-range");
    worldMapRange.value = "custom";
    worldMapRange.dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    target.querySelector("#world-map-start-date").value = "2026-11-01";
    target.querySelector("#world-map-start-date").dispatchEvent(new Event("change", { bubbles: true }));
    target.querySelector("#world-map-end-date").value = "2026-11-07";
    target.querySelector("#world-map-end-date").dispatchEvent(new Event("change", { bubbles: true }));
    await vi.waitFor(() => expect(requests.some(request => request.url.startsWith("/api/geography?")
      && request.url.includes("startDate=2026-11-01") && request.url.includes("endDate=2026-11-07"))).toBe(true));
    const worldMapServer = target.querySelector("#world-map-server");
    worldMapServer.value = "survival";
    worldMapServer.dispatchEvent(new Event("change", { bubbles: true }));
    await vi.waitFor(() => expect(requests.some(request => request.url.startsWith("/api/geography?")
      && request.url.includes("serverId=survival") && request.url.includes("startDate=2026-11-01")
      && request.url.includes("endDate=2026-11-07"))).toBe(true));
    worldMapFilter.querySelector("[data-clear-filters]").click();
    await vi.waitFor(() => expect(requests.some(request => request.url === "/api/geography?range=7d")).toBe(true));
    expect(worldMapRange.value).toBe("7d");
    expect(target.querySelector("#world-map-start-date").value).toBe("");
    expect(target.querySelector("#world-map-end-date").value).toBe("");
    expect(worldMapServer.value).toBe("");
    const mapAccessibility = await axe.run(worldMapView, {
      runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"] },
      rules: { "color-contrast": { enabled: false } }
    });
    expect(mapAccessibility.violations).toEqual([]);

    target.querySelector('[data-view-target="audit"]').click();
    await tick();
    const auditView = target.querySelector("#view-audit");
    expect(auditView.hidden).toBe(false);
    expect(auditView.querySelector(".audit-log-card")).not.toBeNull();
    expect(auditView.querySelector(".audit-log-table-scroll")).not.toBeNull();
    expect(target.querySelector('[data-view-target="audit"]').classList.contains("active")).toBe(true);
    await vi.waitFor(() => expect(target.querySelector("#audit-entries").textContent)
      .toContain("<img src=x onerror=alert(1)>"));
    expect(target.querySelector("#audit-entries img")).toBeNull();

    const accessibility = await axe.run(auditView, {
      runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"] },
      rules: { "color-contrast": { enabled: false } }
    });
    expect(accessibility.violations).toEqual([]);

    document.dispatchEvent(new CustomEvent("baseline-admin-record-action", {
      detail: { action: "server.register", fields: { serverId: "lobby" } }
    }));

    await vi.waitFor(() => expect(target.querySelector("#audit-entries").textContent)
      .toContain("server.register"));
    const actionRequest = requests.find(request => request.url === "/api/action"
      && JSON.parse(request.options.body).action === "server.register");
    expect(actionRequest.options.method).toBe("POST");
    expect(JSON.parse(actionRequest.options.body)).toEqual({
      action: "server.register",
      fields: { serverId: "lobby" }
    });
    expect(requests.some(request => request.url === "/api/audit")).toBe(true);

    target.querySelector('[data-view-target="statistics"]').click();
    await tick();
    const statisticsView = target.querySelector("#view-statistics");
    const statisticsFilter = target.querySelector("#statistics-filter");
    expect(statisticsView.hidden).toBe(false);
    expect(statisticsFilter.classList.contains("page-filter-panel")).toBe(true);
    expect(statisticsFilter.querySelectorAll("[data-clear-filters]")).toHaveLength(1);
    expect(statisticsFilter.querySelector('button[type="submit"]')).toBeNull();
    const statisticsInfoButton = statisticsFilter.querySelector(".filter-info-button");
    expect(statisticsInfoButton.getAttribute("aria-label")).toBe("Player Stats privacy information");
    expect(statisticsInfoButton.getAttribute("aria-describedby")).toBe("statistics-privacy-tooltip");
    expect(statisticsFilter.querySelector("#statistics-privacy-tooltip").textContent)
      .toContain("All time covers the retained 180-day history");
    expect(statisticsView.querySelector(".statistics-privacy-note")).toBeNull();
    await vi.waitFor(() => expect(target.querySelector("#statistics-summary").textContent)
      .toContain("Players online"));
    expect(target.querySelector("#statistics-summary").textContent).toContain("Unique players");
    expect(target.querySelector("#statistics-server-engagement").textContent).toContain("Survival");
    expect(target.querySelectorAll("#statistics-activity .activity-line")).toHaveLength(2);
    expect(target.querySelector("#statistics-activity-svg-description").textContent).toContain("3 active players, 2 joins");
    expect(target.querySelector("#statistics-player-sessions-panel")).not.toBeNull();
    const statisticsRange = target.querySelector("#statistics-range");
    expect(statisticsRange.value).toBe("all");
    expect([...statisticsRange.options].some(option => option.value === "all" && option.textContent === "All time")).toBe(true);
    await vi.waitFor(() => expect(requests.some(request => request.url.startsWith("/api/statistics?")
      && new URL(request.url, window.location.origin).searchParams.get("range") === "all")).toBe(true));

    target.querySelector("#statistics-leaderboard-tab").click();
    await tick();
    const leaderboardTab = target.querySelector("#statistics-leaderboard-tab");
    const leaderboardRows = () => [...target.querySelectorAll("#statistics-leaderboard-rows tr")];
    expect(leaderboardTab.getAttribute("aria-selected")).toBe("true");
    expect(target.querySelector("#statistics-overview").hidden).toBe(true);
    expect(target.querySelector("#statistics-leaderboard").hidden).toBe(false);
    expect(target.querySelector("#statistics-overview").contains(statisticsFilter)).toBe(false);
    expect(statisticsFilter.hidden).toBe(false);
    expect([...target.querySelectorAll(".statistics-leaderboard-table th")].map(header => header.textContent.trim()))
      .toEqual(["User", "Total Playtime↓", "Amount of Sessions", "Daily Average", "Dedication"]);
    expect(leaderboardRows().map(row => row.cells[0].textContent)).toEqual(["Sam", "Alex"]);
    expect(leaderboardRows()[0].cells[4].textContent).toBe("20%");
    target.querySelector('[data-sort-column="nickname"]').click();
    await tick();
    expect(leaderboardRows().map(row => row.cells[0].textContent)).toEqual(["Alex", "Sam"]);
    target.querySelector('[data-sort-column="totalPlaytimeMillis"]').click();
    await tick();
    expect(leaderboardRows().map(row => row.cells[0].textContent)).toEqual(["Sam", "Alex"]);
    target.querySelector('[data-sort-column="totalPlaytimeMillis"]').click();
    await tick();
    expect(leaderboardRows().map(row => row.cells[0].textContent)).toEqual(["Alex", "Sam"]);
    expect(target.querySelector('[data-sort-column="totalPlaytimeMillis"]').closest("th").getAttribute("aria-sort"))
      .toBe("ascending");
    target.querySelector("#statistics-overview-tab").click();
    await tick();

    const statisticsServer = target.querySelector("#statistics-server");
    const statisticsUser = target.querySelector("#statistics-user");
    statisticsRange.value = "custom";
    statisticsRange.dispatchEvent(new Event("change", { bubbles: true }));
    await tick();
    target.querySelector("#statistics-start-date").value = "2026-11-01";
    target.querySelector("#statistics-start-date").dispatchEvent(new Event("change", { bubbles: true }));
    target.querySelector("#statistics-end-date").value = "2026-11-07";
    target.querySelector("#statistics-end-date").dispatchEvent(new Event("change", { bubbles: true }));
    statisticsServer.value = "survival";
    statisticsServer.dispatchEvent(new Event("change", { bubbles: true }));
    statisticsUser.value = "123e4567-e89b-12d3-a456-426614174000";
    statisticsUser.dispatchEvent(new Event("change", { bubbles: true }));
    await vi.waitFor(() => expect(requests.some(request => request.url.startsWith("/api/statistics?")
      && request.url.includes("startDate=2026-11-01") && request.url.includes("endDate=2026-11-07")
      && request.url.includes("serverId=survival") && request.url.includes("userId=123e4567-e89b-12d3-a456-426614174000"))).toBe(true));
    const statisticsRequest = requests.filter(request => request.url.startsWith("/api/statistics?")).at(-1);
    expect(statisticsRequest.url).toContain("range=custom");
    expect(statisticsRequest.url).toContain("startDate=2026-11-01");
    expect(statisticsRequest.url).toContain("endDate=2026-11-07");
    expect(statisticsRequest.url).toContain("serverId=survival");
    expect(statisticsRequest.url).toContain("userId=123e4567-e89b-12d3-a456-426614174000");
    expect(statisticsUser.options[1].textContent).toBe("Alex");
    await vi.waitFor(() => expect(target.querySelector("#statistics-active-player-card").hidden).toBe(false));
    expect(target.querySelector("#statistics-active-player-card").hidden).toBe(false);
    const playerSessionsPanel = target.querySelector("#statistics-player-sessions-panel");
    expect(playerSessionsPanel).not.toBeNull();
    expect(playerSessionsPanel.classList.contains("statistics-player-sessions-panel")).toBe(true);
    expect(target.querySelectorAll("#statistics-player-session-rows tr")).toHaveLength(1);
    expect(target.querySelector("#statistics-player-session-rows").textContent).toContain("Survival");
    expect(target.querySelector("#statistics-player-session-rows").textContent).toContain("30m");
    expect(target.querySelector("#statistics-active-player-state").textContent).toContain("Active on Survival");
    expect(target.querySelector("#statistics-live-card").hidden).toBe(true);
    expect(target.querySelector("#statistics-chat-volume-card").hidden).toBe(true);
    expect([...target.querySelectorAll("#statistics-summary .stat")]
      .find(card => card.textContent.includes("Unique players")).hidden).toBe(true);
    statisticsFilter.querySelector("[data-clear-filters]").click();
    await vi.waitFor(() => expect(requests.some(request => request.url === "/api/statistics?range=all")).toBe(true));
    expect(statisticsRange.value).toBe("all");
    expect(target.querySelector("#statistics-start-date").value).toBe("");
    expect(target.querySelector("#statistics-end-date").value).toBe("");
    expect(statisticsServer.value).toBe("");
    expect(statisticsUser.value).toBe("");
    expect(target.querySelector("#statistics-player-sessions-panel")).toBeNull();

    const statisticsAccessibility = await axe.run(statisticsView, {
      runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21a", "wcag21aa"] },
      rules: { "color-contrast": { enabled: false } }
    });
    expect(statisticsAccessibility.violations).toEqual([]);

    const viewerToggle = target.querySelector("#viewer-mode-toggle");
    const createButton = target.querySelector("button[data-create-resource]");
    const modifyButton = target.querySelector("button.record-action");
    const editableServerName = target.querySelector('#servers input[name="displayName"]');
    const actionCount = requests.filter(request => request.url === "/api/action").length;
    viewerToggle.click();
    await tick();
    expect(viewerToggle.getAttribute("aria-pressed")).toBe("true");
    expect(target.querySelector("#overview-audit-panel").hidden).toBe(true);
    expect(target.querySelector("#access-role .access-role-full").textContent).toBe("Viewer");
    expect(target.querySelector("#access-role .access-role-abbreviation").textContent).toBe("VWR");
    expect(target.querySelector("#access-role").getAttribute("aria-label")).toBe("Viewer permission");
    await vi.waitFor(() => expect(eventSources).toHaveLength(2));
    const actionHeaders = [...target.querySelectorAll("th[data-actions-column]")];
    const viewerSamUserRow = target.querySelector(`#accounts tr[data-account-id="${samAccountId}"]`);
    expect(actionHeaders).toHaveLength(10);
    expect(actionHeaders.every(header => header.hidden)).toBe(true);
    expect(viewerSamUserRow.closest("table").classList.contains("viewer-mode-actions-hidden")).toBe(true);
    expect(viewerSamUserRow.cells[5].hidden).toBe(true);
    const viewerRoleChip = viewerSamUserRow.querySelector(".role-chip");
    expect(viewerRoleChip.hidden).toBe(false);
    expect(viewerRoleChip.disabled).toBe(true);
    expect(viewerSamUserRow.querySelector("[data-add-association]").hidden).toBe(true);
    expect(viewerSamUserRow.cells[2].querySelector("[data-account-view='links']").hidden).toBe(false);
    expect(target.querySelector("#servers tr td:last-child").hidden).toBe(true);
    expect([...target.querySelectorAll("#roles tr")].map(row => row.cells[0].textContent)).toEqual([
      "Test Central (central)", "Survival (survival)"
    ]);
    expect(eventSources[0].closed).toBe(true);
    expect(eventSources[1].url).toBe("/api/events?viewer=true");
    expect(target.querySelector('[data-view-target="traffic"]').hidden).toBe(true);
    expect(target.querySelector("#view-traffic").hidden).toBe(true);
    expect(target.querySelector('[data-view-target="audit"]').hidden).toBe(true);
    expect(target.querySelector('[data-view-target="status"]').hidden).toBe(false);
    expect(target.querySelector("#relay-traffic-details").textContent).toBe("");
    eventSources[1].emit("relay-traffic", {
      id: 3,
      timestamp: "2026-10-01T10:03:00Z",
      direction: "inbound",
      source: "Survival (survival)",
      type: "MESSAGE",
      data: { message: "sensitive relay content" }
    });
    expect(target.querySelector("#relay-traffic-list").textContent).not.toContain("sensitive relay content");
    expect(createButton.hidden).toBe(true);
    expect(createButton.disabled).toBe(true);
    expect(modifyButton.hidden).toBe(true);
    expect(modifyButton.disabled).toBe(true);
    expect(editableServerName.disabled).toBe(true);
    createButton.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    modifyButton.dispatchEvent(new MouseEvent("click", { bubbles: true }));
    expect(requests.filter(request => request.url === "/api/action")).toHaveLength(actionCount);
    const auditRequestCount = requests.filter(request => request.url === "/api/audit").length;
    target.querySelector('[data-view-target="audit"]').click();
    expect(window.location.pathname).toBe("/overview");
    expect(requests.filter(request => request.url === "/api/audit")).toHaveLength(auditRequestCount);
    target.querySelector('[data-view-target="settings"]').click();
    expect(target.querySelector("#central-settings-form").hidden).toBe(true);
    expect(target.querySelector("#theme-select").hidden).toBe(false);
    target.querySelector('[data-view-target="status"]').click();
    await vi.waitFor(() => expect(target.querySelector("#discord-diagnostics").textContent)
      .toContain("Manage Webhooks"));
    viewerToggle.click();
    await tick();
    expect(viewerToggle.getAttribute("aria-pressed")).toBe("false");
    expect(target.querySelector("#access-role .access-role-full").textContent).toBe("Loopback");
    expect(target.querySelector("#access-role .access-role-abbreviation").textContent).toBe("LB");
    expect(target.querySelector("#access-role").getAttribute("aria-label")).toBe("Loopback permission");
    await vi.waitFor(() => expect(eventSources).toHaveLength(3));
    expect(actionHeaders.every(header => !header.hidden)).toBe(true);
    expect(viewerSamUserRow.closest("table").classList.contains("viewer-mode-actions-hidden")).toBe(false);
    expect(viewerRoleChip.disabled).toBe(false);
    expect(target.querySelector("#servers tr td:last-child").hidden).toBe(false);
    expect([...target.querySelectorAll("#roles tr")].map(row => row.cells[0].textContent)).toEqual([
      "Test Central (central)", "Survival (survival)"
    ]);
    expect(target.querySelector('[data-view-target="audit"]').hidden).toBe(false);
    expect(target.querySelector("#central-settings-form").hidden).toBe(false);
    expect(eventSources[2].url).toBe("/api/events");
    expect(target.querySelector('[data-view-target="traffic"]').hidden).toBe(false);
    expect(createButton.disabled).toBe(false);
    expect(editableServerName.disabled).toBe(false);
  } finally {
    unmount(component);
    target.remove();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  }
}, 30_000);