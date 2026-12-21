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
  import ActionForm from "./components/ActionForm.svelte";

  const authMode = document.documentElement.dataset.authMode || "loopback";
  const serverName = document.querySelector('meta[name="baseline-server-name"]')?.content || "Central";
  const logoUrl = document.querySelector('meta[name="baseline-logo-url"]')?.content || "./assets/favicon.png";
  const supportedThemes = new Set(["clean-dark", "blade-runner", "minecraft", "hytale", "clean",
    "clean-darker", "liquid-glass"]);
  function initialTheme() {
    try {
      const prefix = "baseline-admin-theme=";
      const savedCookie = document.cookie.split(";").map(cookie => cookie.trim())
        .find(cookie => cookie.startsWith(prefix));
      const savedTheme = savedCookie ? decodeURIComponent(savedCookie.slice(prefix.length)) : "clean-dark";
      const selected = savedTheme === "amoled" ? "clean-darker" : savedTheme;
      return supportedThemes.has(selected) ? selected : "clean-dark";
    } catch {
      return "clean-dark";
    }
  }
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
  let accessRoleLabel = $derived(viewerMode ? "Viewer" : authMode === "oidc" ? "Administrator" : "Loopback");
  let accessRoleAbbreviation = $derived(viewerMode ? "VWR" : authMode === "oidc" ? "ADM" : "LB");
  let selectedTheme = $state(initialTheme());
  let currentPage = $state(pageFromLocation());
  let currentUserId = $state(userIdFromLocation());
  let currentUserSearch = $state(userSearchFromLocation());
  let selectedServerId = $state("");
  let resourceDrafts = $state<Record<string, boolean>>({});
  let navigationExpanded = $state(false);
  let overviewData = $state<any>(null);
  let overviewAuditEntries = $state<any[]>([]);
  let operationChannels = $state({ "chat.say": "", "event.broadcast": "" });
  let auditEntries = $state<any[]>([]);
  let auditStatus = $state("Select Audit Log to load recent actions.");
  let settingsData = $state<any>(null);
  let settingsStatus = $state("");
  let settingsSaveStatus = $state({ central: "", discord: "" });
  let discordDiagnostics = $state<any[]>([]);
  let discordDeliveries = $state<any[]>([]);
  let discordDeliveryStatus = $state("Select Status to load delivery history.");
  let statisticsData = $state<any>(null);
  let statisticsStatus = $state("Select Player Stats to load data.");
  let worldMapData = $state<any>(null);
  let worldMapStatus = $state("Select World Map to load session locations.");
  let relayEvents = $state<any[]>([]);
  let relayEventSequence = 0;
  let toastMessage = $state("");
  let toastVisible = $state(false);
  let serverToken = $state("");
  let associationDialogState = $state<any>(null);
  let mergeDialogState = $state<any>(null);
  let associationDialog: HTMLDialogElement;
  let mergeDialog: HTMLDialogElement;
  let themeSelect: HTMLSelectElement;
  let serverTokenDialog: HTMLDialogElement;
  let toastTimeout: number | undefined;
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

  function formatServerScopeOption(serverId: string) {
    const centralServerId = overviewData?.centralServerId || "baseline";
    const centralServerName = overviewData?.centralServerName || "Baseline";
    if (serverId === centralServerId || serverId === "*") return `${centralServerName} (${centralServerId})`;
    const server = overviewData?.servers?.find(candidate => candidate.id === serverId);
    return server ? `${server.name} (${server.id})` : `${serverId} (${serverId})`;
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
    currentUserId = selectedUserId;
    currentUserSearch = selectedUserSearch;
    const path = pathForPage(safePage, selectedUserId, selectedUserSearch);
    currentPage = safePage;
    navigationExpanded = false;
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


  function openView(page: string, context: { serverId?: string; playerUserId?: string; accountId?: string; accountSearch?: string } = {}) {
    navigate(page as PageName, "push", context.accountId || "", context.accountSearch || "");
    if (page === "servers") selectedServerId = context.serverId || "";
    document.dispatchEvent(new CustomEvent("baseline-admin-open-view", {
      detail: { viewName: page, serverId: context.serverId || "", playerUserId: context.playerUserId || "",
        accountId: context.accountId || "", accountSearch: context.accountSearch || "" }
    }));
  }

  function searchAccounts(value: string) {
    navigate("accounts", "replace", value ? currentUserId : "", value);
  }

  function filterLinksByUser(accountId: string) {
    navigate("links", "replace", accountId, "");
  }

  function dispatchRecordAction(action: string, fields: Record<string, string>, confirmation?: string) {
    document.dispatchEvent(new CustomEvent("baseline-admin-record-action", {
      detail: { action, fields, confirmation }
    }));
  }

  function dispatchMergeAccount(accountId: string) {
    document.dispatchEvent(new CustomEvent("baseline-admin-merge-account", { detail: { accountId } }));
  }

  function dispatchAddAssociation(accountId: string) {
    document.dispatchEvent(new CustomEvent("baseline-admin-add-association", {
      detail: { association: "role", accountId }
    }));
  }

  function selectServer(serverId: string) {
    selectedServerId = selectedServerId === serverId ? "" : serverId;
  }

  function setResourceDraft(kind: string, visible: boolean) {
    document.dispatchEvent(new CustomEvent("baseline-admin-resource-draft-change", {
      detail: { kind, visible }
    }));
  }

  function toggleViewerMode() {
    document.dispatchEvent(new Event("baseline-admin-toggle-viewer-mode"));
  }

  function selectTheme(theme: string) {
    document.dispatchEvent(new CustomEvent("baseline-admin-theme-selected", { detail: { theme } }));
  }

  async function signOut() {
    try {
      const response = await fetch("/auth/logout", {
        method: "POST",
        headers: { "X-CSRF-Token": document.querySelector('meta[name="csrf-token"]')?.content || "" }
      });
      if (!response.ok) throw new Error("Sign out failed");
      window.location.assign("/auth/login");
    } catch (error) {
      publishToast(error instanceof TypeError
        ? "The Central server could not be reached. Check your connection and try again."
        : error instanceof Error ? error.message : "Sign out failed. Try again.");
    }
  }

  async function copyServerToken() {
    const tokenInput = serverTokenDialog?.querySelector<HTMLInputElement>("#server-token-value");
    if (!tokenInput) return;
    tokenInput.select();
    try {
      await navigator.clipboard.writeText(serverToken);
      publishToast("Token copied");
    } catch {
      publishToast("Select and copy the token manually");
    }
  }

  function publishToast(message: string) {
    document.dispatchEvent(new CustomEvent("baseline-admin-toast", { detail: { message } }));
  }

  function openServerToken(message: string) {
    const token = message.match(/:\s*([A-Za-z0-9_-]+)\s*$/)?.[1];
    if (!token || !serverTokenDialog || serverTokenDialog.open) return;
    serverToken = token;
    serverTokenDialog.showModal();
  }

  function clearServerToken() {
    serverToken = "";
  }

  function closeAssociationDialog() {
    associationDialogState = null;
    if (associationDialog?.open) associationDialog.close();
  }

  function closeMergeDialog() {
    mergeDialogState = null;
    if (mergeDialog?.open) mergeDialog.close();
  }

  function showAssociationDialog(dialogState: any) {
    associationDialogState = dialogState;
    if (!associationDialog?.open) associationDialog?.showModal();
  }

  function showMergeDialog(dialogState: any) {
    mergeDialogState = dialogState;
    if (!mergeDialog?.open) mergeDialog?.showModal();
  }

  function setOperationChannel(action: "chat.say" | "event.broadcast", channel: string) {
    operationChannels = { ...operationChannels, [action]: channel };
  }

  function toggleNavigation() {
    navigationExpanded = !navigationExpanded;
  }

  function openThemePicker() {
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
      document.documentElement.dataset.viewerMode = String(viewerMode);
      document.body.classList.toggle("viewer-mode", viewerMode);
      if (viewerMode) relayEvents = [];
      if (viewerMode && ["traffic", "audit"].includes(currentPage)) navigate("overview", "replace");
    };
    window.addEventListener("popstate", onPopState);
    window.addEventListener("viewer-mode-changed", onViewerModeChanged);
    const onOverviewUpdated = event => overviewData = event.detail;
    const onOverviewAuditUpdated = event => overviewAuditEntries = event.detail;
    const onOperationChannelRestored = event => setOperationChannel(event.detail.action, event.detail.channel);
    const onResourceDraftChange = event => {
      resourceDrafts = { ...resourceDrafts, [event.detail.kind]: event.detail.visible };
    };
    const onActionCompleted = event => {
      if (event.detail.succeeded && event.detail.draftKind) {
        resourceDrafts = { ...resourceDrafts, [event.detail.draftKind]: false };
      }
    };
    const onServerOpened = event => {
      if (event.detail.viewName === "servers" && event.detail.serverId) selectedServerId = event.detail.serverId;
    };
    const onAuditState = event => {
      auditEntries = event.detail.entries;
      auditStatus = event.detail.status;
    };
    const onSettingsState = event => {
      settingsData = event.detail.settings;
      settingsStatus = event.detail.status;
    };
    const onDiscordStatusState = event => {
      discordDiagnostics = event.detail.diagnostics;
      discordDeliveries = event.detail.deliveries;
      discordDeliveryStatus = event.detail.status;
    };
    const onStatisticsState = event => {
      if (!event.detail.loading) statisticsData = event.detail.statistics;
      statisticsStatus = event.detail.status;
    };
    const onWorldMapState = event => {
      worldMapData = event.detail.data;
      worldMapStatus = event.detail.status;
    };
    const onThemeState = event => selectedTheme = event.detail.theme;
    const onServerToken = event => openServerToken(event.detail.message);
    const onOpenAssociationDialog = event => showAssociationDialog(event.detail);
    const onOpenMergeDialog = event => showMergeDialog(event.detail);
    const onToast = event => {
      toastMessage = event.detail.message;
      toastVisible = true;
      window.clearTimeout(toastTimeout);
      toastTimeout = window.setTimeout(() => toastVisible = false, 2800);
    };
    const onRelayTrafficEvent = event => {
      if (viewerMode) return;
      relayEvents = [{ ...event.detail, baselineRelayId: `relay-${++relayEventSequence}` }, ...relayEvents].slice(0, 200);
    };
    const onRelayTrafficClear = () => relayEvents = [];
    const onSettingsSaved = event => {
      const key = event.detail.action === "central.settings.save" ? "central" : "discord";
      settingsSaveStatus = { ...settingsSaveStatus, [key]: event.detail.message };
    };
    const onConnectionStatus = event => {
      connectionMessage = event.detail.message;
      connectionState = event.detail.status;
    };
    document.addEventListener("baseline-admin-overview-updated", onOverviewUpdated);
    document.addEventListener("baseline-admin-overview-audit-updated", onOverviewAuditUpdated);
    document.addEventListener("baseline-admin-operation-channel-restored", onOperationChannelRestored);
    document.addEventListener("baseline-admin-resource-draft-change", onResourceDraftChange);
    document.addEventListener("baseline-admin-action-completed", onActionCompleted);
    document.addEventListener("baseline-admin-open-view", onServerOpened);
    document.addEventListener("baseline-admin-connection-status", onConnectionStatus);
    document.addEventListener("baseline-admin-audit-state", onAuditState);
    document.addEventListener("baseline-admin-settings-state", onSettingsState);
    document.addEventListener("baseline-admin-discord-status-state", onDiscordStatusState);
    document.addEventListener("baseline-admin-statistics-state", onStatisticsState);
    document.addEventListener("baseline-admin-world-map-state", onWorldMapState);
    document.addEventListener("baseline-admin-theme-state", onThemeState);
    document.addEventListener("baseline-admin-server-token", onServerToken);
    document.addEventListener("baseline-admin-open-association-dialog", onOpenAssociationDialog);
    document.addEventListener("baseline-admin-open-merge-dialog", onOpenMergeDialog);
    document.addEventListener("baseline-admin-toast", onToast);
    document.addEventListener("baseline-admin-relay-traffic-event", onRelayTrafficEvent);
    document.addEventListener("baseline-admin-relay-traffic-clear", onRelayTrafficClear);
    document.addEventListener("baseline-admin-settings-saved", onSettingsSaved);

    const initialPath = pathForPage(currentPage, userIdFromLocation(), userSearchFromLocation());
    navigate(currentPage, `${window.location.pathname}${window.location.search}` === initialPath ? "none" : "replace",
      userIdFromLocation(), userSearchFromLocation());

    import("../../src/main/resources/eu/hexasis/baseline/admin/js/app.js").then(() => {
      publishRouteChange(currentPage, userIdFromLocation(), userSearchFromLocation());
    }).catch(() => {
      publishToast("Admin panel scripts could not be loaded. Refresh the page to try again.");
      document.dispatchEvent(new CustomEvent("baseline-admin-connection-status", {
        detail: { message: "Admin panel scripts could not be loaded", status: "error" }
      }));
    });

    return () => {
      window.removeEventListener("popstate", onPopState);
      window.removeEventListener("viewer-mode-changed", onViewerModeChanged);
      document.removeEventListener("baseline-admin-overview-updated", onOverviewUpdated);
      document.removeEventListener("baseline-admin-overview-audit-updated", onOverviewAuditUpdated);
      document.removeEventListener("baseline-admin-operation-channel-restored", onOperationChannelRestored);
      document.removeEventListener("baseline-admin-resource-draft-change", onResourceDraftChange);
      document.removeEventListener("baseline-admin-action-completed", onActionCompleted);
      document.removeEventListener("baseline-admin-open-view", onServerOpened);
      document.removeEventListener("baseline-admin-connection-status", onConnectionStatus);
      document.removeEventListener("baseline-admin-audit-state", onAuditState);
      document.removeEventListener("baseline-admin-settings-state", onSettingsState);
      document.removeEventListener("baseline-admin-discord-status-state", onDiscordStatusState);
      document.removeEventListener("baseline-admin-statistics-state", onStatisticsState);
      document.removeEventListener("baseline-admin-world-map-state", onWorldMapState);
      document.removeEventListener("baseline-admin-theme-state", onThemeState);
      document.removeEventListener("baseline-admin-server-token", onServerToken);
      document.removeEventListener("baseline-admin-open-association-dialog", onOpenAssociationDialog);
      document.removeEventListener("baseline-admin-open-merge-dialog", onOpenMergeDialog);
      document.removeEventListener("baseline-admin-toast", onToast);
      window.clearTimeout(toastTimeout);
      document.removeEventListener("baseline-admin-relay-traffic-event", onRelayTrafficEvent);
      document.removeEventListener("baseline-admin-relay-traffic-clear", onRelayTrafficClear);
      document.removeEventListener("baseline-admin-settings-saved", onSettingsSaved);
    };
  });
</script>

<svelte:head>
  <title>{serverName} | {pageTitles[currentPage]}</title>
</svelte:head>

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
            aria-label={`${accessRoleLabel} permission`}
            title={`${accessRoleLabel} permission`}>
        <span class="access-role-full" aria-hidden="true">{accessRoleLabel}</span>
        <span class="access-role-abbreviation" aria-hidden="true">{accessRoleAbbreviation}</span>
      </span>
      {#if authMode === "oidc"}
        <button id="logout-button" class="quiet-button icon-button" type="button" aria-label="Sign out" title="Sign out" onclick={signOut}>
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M10 17l5-5-5-5M15 12H3M12 3h7a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-7" /></svg>
        </button>
      {:else}
        <button id="viewer-mode-toggle" class="quiet-button icon-button" type="button"
                aria-label="Toggle viewer mode" title="Toggle viewer mode"
                aria-pressed={viewerMode} onclick={toggleViewerMode}>
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="M2 12s3.6-7 10-7 10 7 10 7-3.6 7-10 7S2 12 2 12Z" /><circle cx="12" cy="12" r="3" /></svg>
        </button>
      {/if}
      <div id="theme-picker" class="theme-picker">
        <button id="theme-picker-toggle" class="quiet-button icon-button" type="button" aria-label="Choose theme" title="Choose theme" onclick={openThemePicker}>
          <svg aria-hidden="true" viewBox="0 0 24 24"><path d="m14.5 6.5 3 3M5 21c1.7-1.6 1.1-3.1 2.5-4.5s4.1-1 5.5-2.5l7-7a2.12 2.12 0 0 0-3-3l-7 7C8.5 12.5 9 15 7.5 16.5S3.4 18.4 5 21Z" /></svg>
        </button>
        <select id="theme-select" bind:this={themeSelect} class="theme-select-overlay" aria-label="Select theme" tabindex="-1"
                value={selectedTheme} onchange={(event) => selectTheme(event.currentTarget.value)}>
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
               hidden={viewerMode && ["traffic", "audit"].includes(page)}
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

      <UsersPage active={currentPage === "accounts"} accounts={overviewData?.accounts || []} loaded={Boolean(overviewData)}
                 viewerMode={viewerMode} accountFilterId={currentUserId} accountSearch={currentUserSearch}
                 {openView} onSearch={searchAccounts} onRecordAction={dispatchRecordAction}
                 onMergeAccount={dispatchMergeAccount} onAddAssociation={dispatchAddAssociation} />

      <LinksPage active={currentPage === "links"} accounts={overviewData?.accounts || []}
                 selectedAccountId={currentUserId} viewerMode={viewerMode} onFilterUser={filterLinksByUser}
                 {openView} onRecordAction={dispatchRecordAction} />

      <ServersPage active={currentPage === "servers"} servers={overviewData?.servers || []}
                   selectedServerId={selectedServerId} viewerMode={viewerMode} onSelectServer={selectServer}
                   onRecordAction={dispatchRecordAction} draftOpen={resourceDrafts.server || false}
                   onStartDraft={() => setResourceDraft("server", true)} onCancelDraft={() => setResourceDraft("server", false)} />

      <ChannelsPage active={currentPage === "channels"} channels={overviewData?.channels || []}
                    servers={overviewData?.servers || []} centralServerId={overviewData?.centralServerId || "baseline"}
                    centralServerName={overviewData?.centralServerName || "Baseline"} viewerMode={viewerMode}
                    draftOpen={resourceDrafts.channel || false} onRecordAction={dispatchRecordAction}
                    onStartDraft={() => setResourceDraft("channel", true)} onCancelDraft={() => setResourceDraft("channel", false)} />

      <RolesPage active={currentPage === "roles"} data={overviewData} viewerMode={viewerMode}
                 draftOpen={resourceDrafts.role || false} onRecordAction={dispatchRecordAction}
                 onStartDraft={() => setResourceDraft("role", true)} onCancelDraft={() => setResourceDraft("role", false)} />

      <MappingsPage active={currentPage === "discord"} channels={overviewData?.discordChannels || []}
                    roles={overviewData?.discordRoles || []} viewerMode={viewerMode}
                    channelDraftOpen={resourceDrafts["channel-mapping"] || false}
                    roleDraftOpen={resourceDrafts["role-mapping"] || false}
                    onRecordAction={dispatchRecordAction}
                    onStartDraft={setResourceDraft} onCancelDraft={(kind) => setResourceDraft(kind, false)} />

      <OperationsPage active={currentPage === "operations"} channels={overviewData?.channels || []} viewerMode={viewerMode}
                      globalChannel={overviewData?.globalChannel || "baseline/general"}
                      messageChannel={operationChannels["chat.say"]} eventChannel={operationChannels["event.broadcast"]}
                      onChannelChange={setOperationChannel} />

      <AuditLogPage active={currentPage === "audit"} {auditEntries} {auditStatus} />

      <StatusPage active={currentPage === "status"} {discordDiagnostics} {discordDeliveries} deliveryStatus={discordDeliveryStatus} />

      <RelayTrafficPage active={currentPage === "traffic"} events={relayEvents} viewerMode={viewerMode} />

      <SettingsPage active={currentPage === "settings"} settings={settingsData} loadStatus={settingsStatus} saveStatus={settingsSaveStatus} viewerMode={viewerMode} />

      <PlayerStatsPage active={currentPage === "statistics"} statistics={statisticsData} status={statisticsStatus} />

      <WorldMapPage active={currentPage === "world-map"} servers={overviewData?.servers || []}
                    geography={worldMapData} status={worldMapStatus} />
    </div>
  </div>
  <datalist id="server-options">
    {#each overviewData?.servers || [] as server (server.id)}<option value={server.id} label={server.name}></option>{/each}
  </datalist>
  <datalist id="scope-options">
    <option value={overviewData?.centralServerId || "baseline"} label={formatServerScopeOption(overviewData?.centralServerId || "baseline")}></option>
    {#each overviewData?.servers || [] as server (server.id)}<option value={server.id} label={formatServerScopeOption(server.id)}></option>{/each}
  </datalist>
  <datalist id="channel-options">
    {#each overviewData?.channels || [] as channel (channel.reference)}<option value={channel.reference}></option>{/each}
  </datalist>
  <datalist id="role-options">
    {#each overviewData?.roles || [] as role (role)}<option value={role}></option>{/each}
  </datalist>
</main>
<dialog id="association-dialog" bind:this={associationDialog} class="association-dialog" aria-label="Add account association" onclose={() => associationDialogState = null}>
  {#if associationDialogState}
    {#if associationDialogState.kind === "identity"}
      <ActionForm className="action-form detail-form" action="account.link">
        <input type="hidden" name="accountId" value={associationDialogState.accountId}>
        <h3>Add identity mapping</h3>
        <label>Platform<select name="platform"><option value="minecraft">minecraft</option><option value="discord">discord</option></select></label>
        <label>External ID<input name="externalId" required></label>
        <button type="submit">Add mapping</button>
        <button class="quiet-button" type="button" onclick={closeAssociationDialog}>Cancel</button>
      </ActionForm>
    {:else}
      <ActionForm className="action-form detail-form" action="role.grant" roleSelection>
        <input type="hidden" name="accountId" value={associationDialogState.accountId}>
        <h3>Add role</h3>
        <label>Role<select name="roleReference" required><option value="">Select a role</option>{#each associationDialogState.roles as role (role)}<option value={role}>{role}</option>{/each}</select></label>
        <button type="submit">Add role</button>
        <button class="quiet-button" type="button" onclick={closeAssociationDialog}>Cancel</button>
      </ActionForm>
    {/if}
  {/if}
</dialog>
<dialog id="account-merge-dialog" bind:this={mergeDialog} class="association-dialog" aria-labelledby="account-merge-title" onclose={() => mergeDialogState = null}>
  {#if mergeDialogState}
    <ActionForm className="action-form detail-form" action="account.merge">
      <input type="hidden" name="accountId" value={mergeDialogState.accountId}>
      <h3 id="account-merge-title">Merge user</h3>
      <label>Merge with<select name="otherAccountId" required><option value="">Select a user</option>{#each mergeDialogState.options as option (option.value)}<option value={option.value}>{option.label}</option>{/each}</select></label>
      <button type="submit">Merge users</button>
      <button class="quiet-button" type="button" onclick={closeMergeDialog}>Cancel</button>
    </ActionForm>
  {/if}
</dialog>
<dialog id="server-token-dialog" bind:this={serverTokenDialog} class="association-dialog" aria-labelledby="server-token-title" onclose={clearServerToken}>
  <form method="dialog" class="token-dialog-content">
    <h2 id="server-token-title">Server token reset</h2>
    <input id="server-token-value" type="text" value={serverToken} readonly aria-label="New server token">
    <div class="dialog-actions"><button id="copy-server-token" type="button" onclick={copyServerToken}>Copy token</button><button class="quiet-button">Close</button></div>
  </form>
</dialog>
<div id="toast" class:visible={toastVisible} role="status" aria-live="polite">{toastMessage}</div>
