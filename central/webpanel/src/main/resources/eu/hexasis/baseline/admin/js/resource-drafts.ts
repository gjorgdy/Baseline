import { state } from "./state.js";
import { renderAccounts } from "./users.js";
import { renderChannels } from "./channels.js";
import { renderDiscordMappings } from "./mappings.js";
import { showToast } from "./dom.js";
import { renderRoles } from "./roles.js";
import { renderServers } from "./servers.js";

export function addResourceDraft(kind) {
  if (!state.overviewData) {
    showToast("The resource list is still loading. Try again shortly.");
    return;
  }
  if (state.resourceDrafts.has(kind)) {
    document.querySelector(`[data-draft-kind="${kind}"] input:not([type=hidden])`)?.focus();
    return;
  }
  state.resourceDrafts.add(kind);
  if (kind === "account") renderAccounts();
  if (kind.startsWith("account-link-")) document.dispatchEvent(new CustomEvent("baseline-admin-link-draft-change", {
    detail: { kind, visible: true }
  }));
  if (kind === "server") renderServers(state.overviewData.servers);
  if (kind === "channel") renderChannels(
    state.overviewData.channels, state.overviewData.servers, state.overviewData.centralServerId,
    state.overviewData.centralServerName);
  if (kind === "role") renderRoles(state.overviewData);
  if (kind === "channel-mapping" || kind === "role-mapping") renderDiscordMappings(state.overviewData);
  document.querySelector(`[data-draft-kind="${kind}"] input:not([type=hidden]), [data-draft-kind="${kind}"] select`)?.focus();
}

export function cancelResourceDraft(kind) {
  state.resourceDrafts.delete(kind);
  if (kind === "account") renderAccounts();
  if (kind.startsWith("account-link-")) document.dispatchEvent(new CustomEvent("baseline-admin-link-draft-change", {
    detail: { kind, visible: false }
  }));
  if (kind === "server") renderServers(state.overviewData.servers);
  if (kind === "channel") renderChannels(
    state.overviewData.channels, state.overviewData.servers, state.overviewData.centralServerId,
    state.overviewData.centralServerName);
  if (kind === "role") renderRoles(state.overviewData);
  if (kind === "channel-mapping" || kind === "role-mapping") renderDiscordMappings(state.overviewData);
}