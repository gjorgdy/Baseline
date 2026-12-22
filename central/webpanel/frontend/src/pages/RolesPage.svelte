<script lang="ts">
  import { tick } from "svelte";
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";
  import ActionForm from "../components/ActionForm.svelte";
  import { roleColorForDisplay } from "../utils/role-colors";

  let { active, data, viewerMode, draftOpen, onRecordAction, onStartDraft, onCancelDraft } = $props<{
    active: boolean;
    data: any;
    viewerMode: boolean;
    draftOpen: boolean;
    onRecordAction: (action: string, fields: Record<string, string>, confirmation?: string) => void;
    onStartDraft: () => void;
    onCancelDraft: () => void;
  }>();
  let search = $state("");
  let editValues = $state<Record<string, string>>({});

  const roleReferences = $derived(data?.roles || []);
  const roleDetails = $derived(new Map((data?.roleDetails || []).map(role => [`${role.scope}/${role.roleId}`, role])));
  const parentByChild = $derived(new Map((data?.roleParents || []).map(relation => [relation.childRole, relation.parentRole])));
  const roles = $derived.by(() => {
    const assignments = new Map<string, number>();
    (data?.accounts || []).forEach(account => account.roles.forEach(role => {
      const reference = `${role.scope}/${role.roleId}`;
      assignments.set(reference, (assignments.get(reference) || 0) + 1);
    }));
    return roleReferences.map(reference => ({
      reference,
      scope: reference.slice(0, reference.lastIndexOf("/")),
      roleId: reference.slice(reference.lastIndexOf("/") + 1),
      details: roleDetails.get(reference) || {},
      assignmentCount: assignments.get(reference) || 0
    }));
  });
  const filteredRoles = $derived(roles.filter(role =>
    [role.reference, role.details.displayName, role.details.color, role.details.priority, parentByChild.get(role.reference)]
      .join(" ").toLowerCase().includes(search.toLowerCase())));
  const roleTree = $derived.by(() => buildRoleTree());

  function scopeLabel(scope: string) {
    const centralServerId = data?.centralServerId || "baseline";
    const centralServerName = data?.centralServerName || "Baseline";
    if (scope === centralServerId || scope === "*") return `${centralServerName} (${centralServerId})`;
    const server = (data?.servers || []).find(candidate => candidate.id === scope);
    return server ? `${server.name} (${server.id})` : `${scope} (${scope})`;
  }

  function roleReferenceLabel(reference: string) {
    const separator = reference.lastIndexOf("/");
    return `${scopeLabel(reference.slice(0, separator))}/${reference.slice(separator + 1)}`;
  }

  function buildRoleTree() {
    const roleByReference = new Map(roles.map(role => [role.reference, role]));
    const childrenByParent = new Map<string, string[]>();
    parentByChild.forEach((parent, child) => {
      if (!roleByReference.has(parent) || !roleByReference.has(child)) return;
      const children = childrenByParent.get(parent) || [];
      children.push(child);
      childrenByParent.set(parent, children);
    });
    childrenByParent.forEach(children => children.sort((left, right) => left.localeCompare(right)));
    const visited = new Set<string>();
    const addBranch = (reference: string, ancestry = new Set<string>()): any => {
      const role = roleByReference.get(reference);
      if (!role || visited.has(reference) || ancestry.has(reference)) return null;
      visited.add(reference);
      const nextAncestry = new Set(ancestry).add(reference);
      const children = (childrenByParent.get(reference) || [])
        .map(child => addBranch(child, nextAncestry)).filter(Boolean);
      return { ...role, children };
    };
    const roots = roles.filter(role => !roleByReference.has(parentByChild.get(role.reference)));
    const branches = roots.map(role => addBranch(role.reference)).filter(Boolean);
    roles.forEach(role => {
      if (!visited.has(role.reference)) {
        const branch = addBranch(role.reference);
        if (branch) branches.push(branch);
      }
    });
    return branches;
  }

  function parentOptions(role: any) {
    const centralServerId = data?.centralServerId || "baseline";
    return roles.filter(candidate => candidate.reference !== role.reference
      && (candidate.scope === centralServerId || candidate.scope === "*" || candidate.scope === role.scope));
  }

  function formId(role: any) {
    return `role-edit-${encodeURIComponent(role.reference)}`;
  }

  function valueFor(key: string, initialValue: unknown) {
    return editValues[key] ?? String(initialValue ?? "");
  }

  function updateEditValue(key: string, event: Event) {
    editValues = { ...editValues, [key]: (event.currentTarget as HTMLInputElement | HTMLSelectElement).value };
  }

  function runDelete(event: MouseEvent, role: any) {
    event.stopPropagation();
    onRecordAction("role.delete", { scope: role.scope, roleId: role.roleId },
      `Permanently delete role ${role.reference}? Its assignments, mappings, and inheritance links will be removed.`);
  }

  function cancelDraft(event: MouseEvent) {
    event.stopPropagation();
    onCancelDraft();
  }

  async function createDraft() {
    if (viewerMode) return;
    onStartDraft();
    await tick();
    document.querySelector<HTMLElement>('[data-draft-kind="role"] input:not([type=hidden])')?.focus();
  }

  function setSearch(value: string) {
    search = value;
  }
</script>

<Page viewId="view-roles" title="Roles" {active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Defined roles" titleId="defined-roles-title">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#roles" searchPlaceholder="Search roles" searchLabel="Search roles" createResource="role" createLabel="Create role" searchValue={search} onSearch={setSearch} onCreate={createDraft} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
      <DataTable tableClass="scope-resource-table">
        {#snippet header()}
          <tr><th>Scope</th><th>Role ID</th><th>Display name</th><th>Color</th><th>Priority</th><th>Parent role</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
        {/snippet}
        <tbody id="roles">
          {#if filteredRoles.length}
            {#each filteredRoles as role (role.reference)}
            {@const editId = formId(role)}
            {@const parent = parentByChild.get(role.reference) || ""}
            <tr>
              <td class="account-id">{scopeLabel(role.scope)}</td><td class="account-id">{role.roleId}</td>
              <td><input class="resource-edit-input" type="text" name="displayName" form={editId}
                         value={valueFor(`${role.reference}:displayName`, role.details.displayName || role.roleId)}
                         data-initial-value={role.details.displayName || role.roleId} aria-label="Role display name" maxlength="100" required
                         disabled={viewerMode} oninput={(event) => updateEditValue(`${role.reference}:displayName`, event)}></td>
              <td><input class="resource-edit-input" type="text" name="color" form={editId}
                         value={valueFor(`${role.reference}:color`, role.details.color)} data-initial-value={role.details.color || ""}
                         aria-label="Role color" maxlength="7" disabled={viewerMode} oninput={(event) => updateEditValue(`${role.reference}:color`, event)}></td>
              <td><input class="resource-edit-input" type="number" name="priority" form={editId}
                         value={valueFor(`${role.reference}:priority`, role.details.priority ?? 0)} data-initial-value={role.details.priority ?? 0}
                         aria-label="Role priority" step="1" required disabled={viewerMode} oninput={(event) => updateEditValue(`${role.reference}:priority`, event)}></td>
              <td><select class="resource-edit-input" name="parentRole" form={editId} value={valueFor(`${role.reference}:parentRole`, parent)}
                          data-initial-value={parent} aria-label="Parent role" disabled={viewerMode} onchange={(event) => updateEditValue(`${role.reference}:parentRole`, event)}>
                <option value="">None</option>
                {#each parentOptions(role) as candidate (candidate.reference)}<option value={candidate.reference}>{candidate.reference}</option>{/each}
              </select></td>
              <td hidden={viewerMode}><div class="resource-actions">
                <ActionForm id={editId} className="resource-edit-form" action="role.update">
                  <input type="hidden" name="scope" value={role.scope}><input type="hidden" name="roleId" value={role.roleId}>
                  <button class="small-button" type="submit">Save</button>
                </ActionForm>
                <button class="quiet-button small-button destructive-button record-action" type="button" data-action="role.delete"
                        data-fields={JSON.stringify({ scope: role.scope, roleId: role.roleId })}
                        data-confirm={`Permanently delete role ${role.reference}? Its assignments, mappings, and inheritance links will be removed.`}
                        disabled={viewerMode} hidden={viewerMode} onclick={(event) => runDelete(event, role)}>Delete</button>
              </div></td>
            </tr>
            {/each}
          {:else if search}
            <tr><td colspan="7" class="muted">No matching roles.</td></tr>
          {:else if !draftOpen}
            <tr><td colspan="7" class="muted">No roles have been defined.</td></tr>
          {/if}
          {#if draftOpen && !viewerMode}
            {@const newRoleFormId = "role-define-draft"}
            <tr class="draft-row">
              <td><input class="resource-edit-input" type="text" name="scope" form={newRoleFormId} value={data?.centralServerId || "baseline"} aria-label="Scope" list="scope-options" required></td>
              <td><input class="resource-edit-input" type="text" name="roleId" form={newRoleFormId} aria-label="Role ID" required></td>
              <td><input class="resource-edit-input" type="text" name="displayName" form={newRoleFormId} aria-label="Role display name" maxlength="100"></td>
              <td><input class="resource-edit-input" type="text" name="color" form={newRoleFormId} aria-label="Role color" maxlength="7"></td>
              <td><input class="resource-edit-input" type="number" name="priority" form={newRoleFormId} value="0" aria-label="Role priority" step="1" required></td>
              <td class="muted">None</td>
              <td><div class="resource-actions"><ActionForm id={newRoleFormId} className="resource-edit-form" action="role.define" draftKind="role"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="role" onclick={cancelDraft}>Cancel</button></div></td>
            </tr>
          {/if}
        </tbody>
      </DataTable>
    </Panel>
    <Panel title="Role tree" titleId="role-tree-title" panelClass="role-hierarchy-card">
      <div id="role-hierarchy" class="role-tree-container" aria-live="polite">
        {#if roleTree.length}
          {#snippet renderBranch(role)}
            <li class="role-tree-item">
              <div class="role-tree-node">
                <strong class="role-tree-name" style={`color: ${roleColorForDisplay(role.details.color)}`}>
                  {role.details.displayName || roleReferenceLabel(role.reference)}
                </strong>
                <span class="role-tree-reference">{roleReferenceLabel(role.reference)}</span>
                <span class="role-tree-assignment-count">{role.assignmentCount} assigned</span>
              </div>
              {#if role.children.length}
                <ul class="role-tree-children">
                  {#each role.children as child (child.reference)}{@render renderBranch(child)}{/each}
                </ul>
              {/if}
            </li>
          {/snippet}
          <ul class="role-tree" aria-label="Role inheritance tree">{#each roleTree as root (root.reference)}{@render renderBranch(root)}{/each}</ul>
        {:else}
          <p class="empty-state">No roles have been defined.</p>
        {/if}
      </div>
    </Panel>
  </div>
</Page>