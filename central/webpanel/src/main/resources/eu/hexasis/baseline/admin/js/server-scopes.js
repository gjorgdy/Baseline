const DEFAULT_CENTRAL_SERVER_NAME = "Central";

export function formatServerScope(scope, servers, centralServerName, centralServerId) {
  const resolvedScope = scope == null || scope === "*" || scope === "global" || scope === centralServerId
    ? centralServerId : scope;
  const serverName = resolvedScope === centralServerId
    ? centralServerName || DEFAULT_CENTRAL_SERVER_NAME
    : servers.find(server => server.id === resolvedScope)?.name || resolvedScope;
  return `${serverName} (${resolvedScope})`;
}

export function formatRoleReference(reference, servers, centralServerName, centralServerId) {
  const separator = reference.lastIndexOf("/");
  if (separator <= 0 || separator === reference.length - 1) return reference;
  const scope = reference.slice(0, separator);
  const roleId = reference.slice(separator + 1);
  return `${formatServerScope(scope, servers, centralServerName, centralServerId)}/${roleId}`;
}