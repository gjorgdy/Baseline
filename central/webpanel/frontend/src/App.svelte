<script lang="ts">
  import { onMount } from "svelte";
  import OverviewPage from "./pages/OverviewPage.svelte";
  import UsersPage from "./pages/UsersPage.svelte";
  import LinksPage from "./pages/LinksPage.svelte";
  import ServersPage from "./pages/ServersPage.svelte";
  import ChannelsPage from "./pages/ChannelsPage.svelte";
  import RolesPage from "./pages/RolesPage.svelte";
  import MappingsPage from "./pages/MappingsPage.svelte";
  import OperationsPage from "./pages/OperationsPage.svelte";
  import AuditLogPage from "./pages/AuditLogPage.svelte";
  import StatusPage from "./pages/StatusPage.svelte";
  import RelayTrafficPage from "./pages/RelayTrafficPage.svelte";
  import SettingsPage from "./pages/SettingsPage.svelte";
  import PlayerStatsPage from "./pages/PlayerStatsPage.svelte";
  import WorldMapPage from "./pages/WorldMapPage.svelte";

  const authMode = document.documentElement.dataset.authMode || "loopback";
  const serverName = document.querySelector('meta[name="baseline-server-name"]')?.content || "Central";
  const logoUrl = document.querySelector('meta[name="baseline-logo-url"]')?.content || "./assets/favicon.png";
  const pageNames = ["overview", "statistics", "world-map", "accounts", "links", "roles", "servers", "channels", "discord", "operations", "traffic", "status", "audit", "settings"] as const;
  type PageName = typeof pageNames[number];
  type HistoryMode = "push" | "replace" | "none";
  const routeByPage = new Map<PageName, string>([["accounts", "users"], ["discord", "mappings"]]);
  const pageByRoute = new Map<string, PageName>(pageNames.map(page => [routeByPage.get(page) || page, page]));
  pageByRoute.set("accounts", "accounts");
  pageByRoute.set("discord", "discord");
  const pageTitles: Record<PageName, string> = {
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
  const navigationGroups: { label: string; pages: PageName[] }[] = [
    { label: "Overview, player statistics, and session map", pages: ["overview", "statistics", "world-map"] },
    { label: "Users and integrations", pages: ["accounts", "links", "roles", "servers", "channels", "discord"] },
    { label: "Operations, relay traffic, status, audit log, and settings", pages: ["operations", "traffic", "status", "audit", "settings"] }
  ];
  const navigationCountIds: Partial<Record<PageName, string>> = {
    accounts: "account-count",
    links: "account-link-count",
    roles: "role-count",
    servers: "server-count",
    channels: "channel-count",
    discord: "discord-mapping-count"
  };

  let viewerMode = $state(document.documentElement.dataset.viewerMode === "true");
  let currentPage = $state(pageFromLocation());
  let navigationExpanded = $state(false);
  let overviewData = $state<any>(null);
  let overviewAuditEntries = $state<any[]>([]);
  let connectionMessage = $state("Connecting to live updates");
  let connectionState = $state("connecting");

  function navigationCount(page: PageName) {
    if (!overviewData) return 0;
    if (page === "accounts") return overviewData.accounts?.length || 0;
    if (page === "links") return (overviewData.accounts || []).reduce((total, account) => total + account.links.length, 0);
    if (page === "roles") return overviewData.roles?.length || 0;
    if (page === "servers") return overviewData.servers?.length || 0;
    if (page === "channels") return overviewData.channels?.length || 0;
    if (page === "discord") return (overviewData.discordChannels?.length || 0) + (overviewData.discordRoles?.length || 0);
    return 0;
  }

  function pageFromLocation(): PageName {
    const path = window.location.pathname.replace(/\/$/, "") || "/";
    const route = path === "/" ? "overview" : path.slice(1);
    const page = pageByRoute.get(route) || "overview";
    return viewerMode && ["traffic", "audit"].includes(page) ? "overview" : page;
  }

  function userIdFromLocation() {
    return new URLSearchParams(window.location.search).get("user") || "";
  }

  function userSearchFromLocation() {
    return new URLSearchParams(window.location.search).get("search") || "";
  }

  function pathForPage(page: PageName, userId: string, userSearch: string) {
    const query = new URLSearchParams();
    if (["accounts", "links"].includes(page) && userId) query.set("user", userId);
    if (page === "accounts" && userSearch) query.set("search", userSearch);
    const queryString = query.toString();
    return `/${routeByPage.get(page) || page}${queryString ? `?${queryString}` : ""}`;
  }

  function publishRouteChange(page: PageName, userId: string, userSearch: string) {
    document.dispatchEvent(new CustomEvent("baseline-admin-route-changed", {
      detail: {
        viewName: page,
        accountId: ["accounts", "links"].includes(page) ? userId : "",
        accountSearch: page === "accounts" ? userSearch : ""
      }
    }));
    document.dispatchEvent(new CustomEvent("baseline-admin-view-changed", { detail: { viewName: page } }));
  }

  function navigate(page: PageName, historyMode: HistoryMode = "push", userId = "", userSearch = "") {
    const safePage = viewerMode && ["traffic", "audit"].includes(page) ? "overview" : page;
    const selectedUserId = ["accounts", "links"].includes(safePage) ? userId : "";
    const selectedUserSearch = safePage === "accounts" ? userSearch : "";
    const path = pathForPage(safePage, selectedUserId, selectedUserSearch);
    currentPage = safePage;
    navigationExpanded = false;
    document.title = `${serverName} | ${pageTitles[safePage]}`;
    if (historyMode !== "none" && `${window.location.pathname}${window.location.search}` !== path) {
      window.history[historyMode === "replace" ? "replaceState" : "pushState"]({}, "", path);
    }
    publishRouteChange(safePage, selectedUserId, selectedUserSearch);
  }

  function handleNavigationClick(event: MouseEvent, page: PageName) {
    if (event.metaKey || event.ctrlKey || event.shiftKey || event.altKey || event.button !== 0) return;
    event.preventDefault();
    navigate(page);
  }

  function handleWorkspaceClick(event: MouseEvent) {
    const target = event.target instanceof Element
      ? event.target.closest<HTMLElement>("[data-open-view], [data-account-view]")
      : null;
    if (!target || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey || event.button !== 0) return;

    if (target.dataset.accountView) {
      event.preventDefault();
      const page = target.dataset.accountView as PageName;
      navigate(page, "push", target.dataset.accountId || "", target.dataset.accountSearch || "");
      return;
    }

    const pageName = target.dataset.openView;
    if (!pageName || !pageNames.includes(pageName as PageName)) return;
    event.preventDefault();
    const page = pageName as PageName;
    navigate(page);
    document.dispatchEvent(new CustomEvent("baseline-admin-open-view", {
      detail: {
        viewName: page,
        serverId: target.dataset.serverId || "",
        playerUserId: target.dataset.playerUserId || ""
      }
    }));
  }

  function openView(page: string, context: { serverId?: string; playerUserId?: string } = {}) {
    navigate(page as PageName);
    document.dispatchEvent(new CustomEvent("baseline-admin-open-view", {
      detail: { viewName: page, serverId: context.serverId || "", playerUserId: context.playerUserId || "" }
    }));
  }

  function toggleNavigation() {
    navigationExpanded = !navigationExpanded;
  }

  function openThemePicker() {
    const themeSelect = document.querySelector<HTMLSelectElement>("#theme-select");
    if (!themeSelect) return;
    if (typeof themeSelect.showPicker === "function") {
      themeSelect.showPicker();
      return;
    }
    themeSelect.focus();
    themeSelect.click();
  }

  onMount(() => {
    const onPopState = () => navigate(pageFromLocation(), "replace", userIdFromLocation(), userSearchFromLocation());
    const onViewerModeChanged = event => {
      viewerMode = event.detail.enabled;
      if (viewerMode && ["traffic", "audit"].includes(currentPage)) navigate("overview", "replace");
    };
    window.addEventListener("popstate", onPopState);
    window.addEventListener("viewer-mode-changed", onViewerModeChanged);
    const workspaceContent = document.querySelector(".workspace-content");
    workspaceContent?.addEventListener("click", handleWorkspaceClick);
    const onOverviewUpdated = event => overviewData = event.detail;
    const onOverviewAuditUpdated = event => overviewAuditEntries = event.detail;
    const onConnectionStatus = event => {
      connectionMessage = event.detail.message;
      connectionState = event.detail.status;
    };
    document.addEventListener("baseline-admin-overview-updated", onOverviewUpdated);
    document.addEventListener("baseline-admin-overview-audit-updated", onOverviewAuditUpdated);
    document.addEventListener("baseline-admin-connection-status", onConnectionStatus);

    const initialPath = pathForPage(currentPage, userIdFromLocation(), userSearchFromLocation());
    navigate(currentPage, `${window.location.pathname}${window.location.search}` === initialPath ? "none" : "replace",
      userIdFromLocation(), userSearchFromLocation());

    import("../../src/main/resources/eu/hexasis/baseline/admin/js/app.js").then(() => {
      publishRouteChange(currentPage, userIdFromLocation(), userSearchFromLocation());
    }).catch(() => {
      const connectionStatus = document.querySelector("#connection-status");
      if (!connectionStatus) return;
      connectionStatus.textContent = "Admin panel scripts could not be loaded";
      connectionStatus.dataset.state = "error";
    });

    return () => {
      window.removeEventListener("popstate", onPopState);
      window.removeEventListener("viewer-mode-changed", onViewerModeChanged);
      workspaceContent?.removeEventListener("click", handleWorkspaceClick);
      document.removeEventListener("baseline-admin-overview-updated", onOverviewUpdated);
      document.removeEventListener("baseline-admin-overview-audit-updated", onOverviewAuditUpdated);
      document.removeEventListener("baseline-admin-connection-status", onConnectionStatus);
    };
  });
</script>

<div class="topbar-stack">
  <header class="topbar-shell">
    <div class="topbar">
      <img class="brand-mark" src={logoUrl} alt="">
      <div class="brand-copy"><strong>{serverName}</strong><span>Central Server</span></div>
      <button id="navigation-toggle" class="quiet-button navigation-toggle" type="button"
              aria-expanded={navigationExpanded} aria-controls="admin-navigation"
              aria-label={navigationExpanded ? "Close navigation" : "Open navigation"} onclick={toggleNavigation}>
        <span aria-hidden="true">☰</span>
      </button>
    </div>
  </header>
  <div class="topbar-meta">
    <span id="connection-status" class="connection-status" role="status" aria-live="polite" data-state={connectionState}>{connectionMessage}</span>
    <div class="topbar-actions">
      <span id="access-role" class="access-role"
            aria-label={viewerMode ? "Viewer permission" : authMode === "oidc" ? "Administrator permission" : "Loopback permission"}
            title={viewerMode ? "Viewer permission" : authMode === "oidc" ? "Administrator permission" : "Loopback permission"}>
        {viewerMode ? "VWR" : authMode === "oidc" ? "ADM" : "LB"}
      </span>
      {#if authMode === "oidc"}
        <button id="logout-button" class="quiet-button icon-button" type="button" aria-label="Sign out" title="Sign out">
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M10 17l5-5-5-5M15 12H3M12 3h7a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-7" /></svg>
        </button>
      {:else}
        <button id="viewer-mode-toggle" class="quiet-button icon-button" type="button" aria-label="Toggle viewer mode" title="Toggle viewer mode" aria-pressed="false">
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z" /><circle cx="12" cy="12" r="3" /></svg>
        </button>
      {/if}
      <div id="theme-picker" class="theme-picker">
        <button id="theme-picker-toggle" class="quiet-button icon-button" type="button" aria-label="Choose theme" title="Choose theme" onclick={openThemePicker}>
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="m14.5 6.5 3 3M5 21c1.7-1.6 1.1-3.1 2.5-4.5s4.1-1 5.5-2.5l7-7a2.12 2.12 0 0 0-3-3l-7 7C8.5 12.5 9 15 7.5 16.5S3.4 18.4 5 21Z" /></svg>
        </button>
        <select id="theme-select" class="theme-select-overlay" aria-label="Select theme" tabindex="-1">
          <option value="blade-runner">Blade Runner</option>
          <option value="minecraft">Minecraft</option>
          <option value="hytale">Hytale</option>
          <option value="clean">Clean Light</option>
          <option value="clean-dark">Clean Dark</option>
          <option value="clean-darker">Clean Darker</option>
          <option value="liquid-glass">Liquid Glass</option>
        </select>
      </div>
    </div>
  </div>
</div>

<main>
  <div class="workspace" class:navigation-open={navigationExpanded}>
    <nav id="admin-navigation" class="sidebar" aria-label="Administration sections">
      {#each navigationGroups as group}
        <div class="nav-group" role="group" aria-label={group.label}>
          {#each group.pages as page}
            <a class="nav-button" class:active={currentPage === page} href={pathForPage(page, "", "")}
               data-view-target={page} data-viewer-hide={page === "audit" ? "" : undefined}
               aria-current={currentPage === page ? "page" : undefined}
               onclick={(event) => handleNavigationClick(event, page)}>
              {pageTitles[page]}
              {#if navigationCountIds[page]}
                <span id={navigationCountIds[page]} class="nav-count">{navigationCount(page)}</span>
              {/if}
            </a>
          {/each}
        </div>
      {/each}
    </nav>
    <div class="workspace-content">
      <OverviewPage active={currentPage === "overview"} {overviewData} auditEntries={overviewAuditEntries} {viewerMode} {openView} />

      <UsersPage active={currentPage === "accounts"} />

      <LinksPage active={currentPage === "links"} />

      <ServersPage active={currentPage === "servers"} />

      <ChannelsPage active={currentPage === "channels"} />

      <RolesPage active={currentPage === "roles"} />

      <MappingsPage active={currentPage === "discord"} />

      <OperationsPage active={currentPage === "operations"} />

      <AuditLogPage active={currentPage === "audit"} />

      <StatusPage active={currentPage === "status"} />

      <RelayTrafficPage active={currentPage === "traffic"} />

      <SettingsPage active={currentPage === "settings"} />

      <PlayerStatsPage active={currentPage === "statistics"} />

      <WorldMapPage active={currentPage === "world-map"} />
    </div>
  </div>
  <datalist id="server-options"></datalist>
  <datalist id="scope-options"><option value="*"></option></datalist>
  <datalist id="channel-options"></datalist>
  <datalist id="role-options"></datalist>
</main>
<dialog id="association-dialog" class="association-dialog" aria-label="Add account association"></dialog>
<dialog id="account-merge-dialog" class="association-dialog" aria-labelledby="account-merge-title"></dialog>
<dialog id="server-token-dialog" class="association-dialog" aria-labelledby="server-token-title">
  <form method="dialog" class="token-dialog-content">
    <h2 id="server-token-title">Server token reset</h2>
    <input id="server-token-value" type="text" readonly aria-label="New server token">
    <div class="dialog-actions"><button id="copy-server-token" type="button">Copy token</button><button class="quiet-button">Close</button></div>
  </form>
</dialog>
<div id="toast" role="status" aria-live="polite"></div>
