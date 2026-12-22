import { state } from "./state.js";
import { draftCancelButton, node, recordActionButton, resourceEditForm, resourceEditInput, resourceEditSelect } from "./dom.js";
import { formatRoleReference, formatServerScope } from "./server-scopes.js";
import { roleColorForDisplay } from "./role-colors.js";

const rolesElement = document.querySelector("#roles");

export function renderRoles(data) {
  const centralServerName = data.centralServerName || "Central";
  const centralServerId = data.centralServerId || "central";
  const assignments = new Map();
  data.accounts.forEach(account => account.roles.forEach(role => {
    const reference = `${role.scope}/${role.roleId}`;
    assignments.set(reference, (assignments.get(reference) || 0) + 1);
  }));
  const roleDetails = new Map((data.roleDetails || []).map(role => [`${role.scope}/${role.roleId}`, role]));
  const roles = (data.roles || []).map(reference => ({
    reference,
    assignmentCount: assignments.get(reference) || 0,
    details: roleDetails.get(reference)
  }));
  const parentByChild = new Map((data.roleParents || []).map(relation => [relation.childRole, relation.parentRole]));
  renderRoleHierarchy(roles, data.roleParents || [], data.servers, centralServerName, centralServerId);
  if (!roles.length) {
    if (!state.resourceDrafts.has("role")) {
      const row = node("tr");
      const cell = node("td", "muted", "No roles have been defined.");
      cell.colSpan = 7;
      row.append(cell);
      rolesElement.replaceChildren(row);
      return;
    }
  }
  const rows = roles.map(role => {
    const row = node("tr");
    const [scope, roleId] = role.reference.split("/");
    const scopeCell = node("td", "account-id",
      formatServerScope(scope, data.servers, centralServerName, centralServerId));
    const roleIdCell = node("td", "account-id", roleId);
    const details = role.details || {};
    const editForm = resourceEditForm("role.update", { scope, roleId });
    const nameCell = node("td");
    nameCell.append(resourceEditInput(editForm.id, "displayName", details.displayName || roleId,
      "Role display name", { maxLength: 100, required: true }));
    const colorCell = node("td");
    colorCell.append(resourceEditInput(editForm.id, "color", details.color, "Role color", { maxLength: 7 }));
    const priorityCell = node("td");
    priorityCell.append(resourceEditInput(editForm.id, "priority", details.priority ?? 0, "Role priority", {
      type: "number", step: "1", required: true
    }));
    const parentScope = scope;
    const parentOptions = roles.filter(candidate => {
      const candidateScope = candidate.reference.split("/")[0];
      return candidate.reference !== role.reference
        && (candidateScope === centralServerId || candidateScope === "*" || candidateScope === parentScope);
    }).map(candidate => ({
      value: candidate.reference,
      label: candidate.reference
    }));
    const parentCell = node("td");
    parentCell.append(resourceEditSelect(editForm.id, "parentRole", parentByChild.get(role.reference),
      "Parent role", parentOptions));
    const actionCell = node("td");
    const actionGroup = node("div", "resource-actions");
    actionGroup.append(editForm, recordActionButton("Delete", "role.delete", { scope, roleId },
      `Permanently delete role ${role.reference}? Its assignments, mappings, and inheritance links will be removed.`,
      "quiet-button small-button destructive-button"));
    actionCell.append(actionGroup);
    row.append(scopeCell, roleIdCell, nameCell, colorCell, priorityCell, parentCell, actionCell);
    return row;
  });
  if (state.resourceDrafts.has("role")) rows.push(createRoleDraftRow(centralServerId));
  rolesElement.replaceChildren(...rows);
}

function renderRoleHierarchy(roles, relations, servers, centralServerName, centralServerId) {
  const hierarchyElement = document.querySelector("#role-hierarchy");
  if (!roles.length) {
    hierarchyElement.replaceChildren(node("p", "empty-state", "No roles have been defined."));
    return;
  }

  const rolesByReference = new Map(roles.map(role => [role.reference, role]));
  const parentByChild = new Map();
  const childrenByParent = new Map();
  relations.forEach(relation => {
    if (!rolesByReference.has(relation.childRole) || !rolesByReference.has(relation.parentRole)) return;
    parentByChild.set(relation.childRole, relation.parentRole);
    const children = childrenByParent.get(relation.parentRole) || [];
    children.push(relation.childRole);
    childrenByParent.set(relation.parentRole, children);
  });
  childrenByParent.forEach(children => children.sort((first, second) => first.localeCompare(second)));

  const tree = node("ul", "role-tree");
  tree.setAttribute("aria-label", "Role inheritance tree");
  const renderedRoles = new Set();
  const appendBranch = root => {
    const pendingRoles = [{ reference: root.reference, list: tree }];
    while (pendingRoles.length) {
      const { reference, list } = pendingRoles.pop();
      if (renderedRoles.has(reference)) continue;
      const role = rolesByReference.get(reference);
      if (!role) continue;
      renderedRoles.add(reference);

      const item = node("li", "role-tree-item");
      const details = role.details || {};
      const roleNode = node("div", "role-tree-node");
      const roleName = node("strong", "role-tree-name",
        details.displayName || formatRoleReference(reference, servers, centralServerName, centralServerId));
      roleName.style.color = roleColorForDisplay(details.color);
      roleNode.append(
        roleName,
        node("span", "role-tree-reference",
          formatRoleReference(reference, servers, centralServerName, centralServerId)),
        node("span", "role-tree-assignment-count", `${role.assignmentCount} assigned`)
      );
      item.append(roleNode);
      list.append(item);

      const childReferences = childrenByParent.get(reference) || [];
      if (!childReferences.length) continue;
      const childList = node("ul", "role-tree-children");
      item.append(childList);
      for (let index = childReferences.length - 1; index >= 0; index--) {
        pendingRoles.push({ reference: childReferences[index], list: childList });
      }
    }
  };

  roles.filter(role => !parentByChild.has(role.reference)).forEach(appendBranch);
  roles.filter(role => !renderedRoles.has(role.reference)).forEach(appendBranch);
  hierarchyElement.replaceChildren(tree);
}

function createRoleDraftRow(centralServerId) {
  const row = node("tr", "draft-row");
  const scopeCell = node("td");
  const roleIdCell = node("td");
  const nameCell = node("td");
  const colorCell = node("td");
  const priorityCell = node("td");
  const actionCell = node("td");
  const actionGroup = node("div", "resource-actions");
  const form = resourceEditForm("role.define", {});
  form.dataset.draftKind = "role";
  form.querySelector("button[type=submit]").textContent = "Create";
  scopeCell.append(resourceEditInput(form.id, "scope", centralServerId, "Scope", { required: true, list: "scope-options" }));
  roleIdCell.append(resourceEditInput(form.id, "roleId", "", "Role ID", { required: true }));
  nameCell.append(resourceEditInput(form.id, "displayName", "", "Role display name", {
    maxLength: 100, required: true
  }));
  colorCell.append(resourceEditInput(form.id, "color", "", "Role color", { maxLength: 7 }));
  priorityCell.append(resourceEditInput(form.id, "priority", "0", "Role priority", {
    type: "number", step: "1", required: true
  }));
  actionGroup.append(form, draftCancelButton("role"));
  actionCell.append(actionGroup);
  row.append(scopeCell, roleIdCell, nameCell, colorCell, priorityCell, node("td", "muted", "None"), actionCell);
  return row;
}