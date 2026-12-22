<script lang="ts">
  import { onMount, tick } from "svelte";
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import DataTable from "../components/DataTable.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";
  import ActionForm from "../components/ActionForm.svelte";
  import { roleColorForDisplay } from "../utils/role-colors";

  let {
    active,
    accounts,
    loaded,
    viewerMode,
    accountFilterId,
    accountSearch,
    openView,
    onSearch,
    onRecordAction,
    onMergeAccount,
    onAddAssociation
  } = $props<{
    active: boolean;
    accounts: any[];
    loaded: boolean;
    viewerMode: boolean;
    accountFilterId: string;
    accountSearch: string;
    openView: (page: string, context?: { accountId?: string }) => void;
    onSearch: (value: string) => void;
    onRecordAction: (action: string, fields: Record<string, string>, confirmation?: string) => void;
    onMergeAccount: (accountId: string) => void;
    onAddAssociation: (accountId: string) => void;
  }>();
  let accountDraftOpen = $state(false);
  let nicknameDrafts = $state<Record<string, string>>({});

  const filteredAccounts = $derived(accounts.filter(account => {
    if (accountFilterId && account.id !== accountFilterId) return false;
    if (!accountSearch) return true;
    const rowText = [account.id, account.nickname, account.createdAt,
      ...account.links.map(link => `${link.platform} ${link.username} ${link.externalId}`),
      ...account.roles.map(role => `${role.scope}/${role.roleId}`)].join(" ").toLowerCase();
    return rowText.includes(accountSearch.toLowerCase());
  }));

  onMount(() => {
    const onActionCompleted = event => {
      if (!event.detail.succeeded) return;
      if (event.detail.action === "account.create") accountDraftOpen = false;
      if (["account.nickname", "account.clearNickname"].includes(event.detail.action)) nicknameDrafts = {};
    };
    document.addEventListener("baseline-admin-action-completed", onActionCompleted);
    return () => document.removeEventListener("baseline-admin-action-completed", onActionCompleted);
  });

  function roleRows(roles: any[], accountId: string) {
    const rows: any[][] = [];
    roles.forEach(role => {
      if (!rows.length || rows[rows.length - 1].length === 4) rows.push([]);
      rows[rows.length - 1].push({ ...role, accountId });
    });
    if (!rows.length || rows[rows.length - 1].length === 4) rows.push([]);
    rows[rows.length - 1].push({ addRole: true, accountId });
    return rows;
  }

  function roleLabel(role: any) {
    return `${role.scope}/${role.roleId}`;
  }

  function formatCreatedAt(value: string) {
    const createdAt = new Date(value);
    return Number.isNaN(createdAt.getTime()) ? "Unknown" : createdAt.toLocaleDateString();
  }

  async function createAccountDraft() {
    accountDraftOpen = true;
    await tick();
    document.querySelector<HTMLElement>('[data-draft-kind="account"] input:not([type=hidden])')?.focus();
  }

  function cancelAccountDraft(event: MouseEvent) {
    event.stopPropagation();
    accountDraftOpen = false;
  }

  function goToLinks(event: MouseEvent, account: any) {
    event.stopPropagation();
    openView("links", { accountId: account.id });
  }

  function runRecordAction(event: MouseEvent, action: string, fields: Record<string, string>, confirmation?: string) {
    event.stopPropagation();
    onRecordAction(action, fields, confirmation);
  }
</script>

<Page viewId="view-accounts" title="Users" {active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Users">
      {#snippet actions()}
        <ResourceTableActions searchTarget="#accounts" searchId="account-filter" clearQueryParams="user search" searchPlaceholder="Search users" searchLabel="Search users" createResource="account" createLabel="Create user" searchValue={accountSearch} onSearch={onSearch} onCreate={createAccountDraft} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
      <DataTable tableClass={`account-identity-table${viewerMode ? " viewer-mode-actions-hidden" : ""}`}>
        {#snippet header()}
          <tr><th>Account ID</th><th>Nickname</th><th>Links</th><th>Roles</th><th>Created</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
        {/snippet}
        <tbody id="accounts">
          {#if filteredAccounts.length}
            {#each filteredAccounts as account (account.id)}
            {@const nickname = nicknameDrafts[account.id] ?? account.nickname ?? ""}
            {@const createdAt = new Date(account.createdAt)}
            {@const nicknameFormId = `account-nickname-${account.id}`}
            <tr data-account-id={account.id}>
              <td class="account-id">{account.id}</td>
              <td>
                <input class="resource-edit-input" type="text" name="nickname" form={nicknameFormId} value={nickname}
                       data-initial-value={account.nickname || ""} aria-label="Nickname" maxlength="32"
                       disabled={viewerMode} oninput={(event) => nicknameDrafts = { ...nicknameDrafts, [account.id]: event.currentTarget.value }}>
              </td>
              <td class="account-links-cell">
                <span class="account-link-count">{account.links.length}</span>
                <button class="account-links-button" type="button" data-account-view="links" data-account-id={account.id}
                        aria-label={`View links for ${account.nickname || account.id}`}
                        title={`View links for ${account.nickname || account.id}`} onclick={(event) => goToLinks(event, account)}>
                  <svg aria-hidden="true" viewBox="0 0 24 24" width="16" height="16">
                    <path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2.25" stroke-linecap="round" stroke-linejoin="round" />
                  </svg>
                </button>
              </td>
              <td>
                <div class="association-list">
                  {#each roleRows(account.roles, account.id) as row, rowIndex (rowIndex)}
                    <div class="association-row">
                      {#each row as role (role.addRole ? `add-${role.accountId}` : `${role.scope}/${role.roleId}`)}
                        {#if role.addRole}
                          <button class="quiet-button association-add" type="button" data-add-association="role"
                                  data-account-id={account.id} aria-label="Add role" hidden={viewerMode}
                                  onclick={(event) => { event.stopPropagation(); onAddAssociation(account.id); }}>+</button>
                        {:else}
                          {@const label = roleLabel(role)}
                          {@const fields = { accountId: account.id, scope: role.scope, roleId: role.roleId }}
                          <button class="role-chip association-chip" type="button" data-action="role.revoke"
                                  data-fields={JSON.stringify(fields)} data-confirm={`Remove ${label} from this account?`}
                                  aria-label={`Remove ${label}`}
                                  style={`color: ${roleColorForDisplay(role.color)}; border-color: ${roleColorForDisplay(role.color)}`}
                                  disabled={viewerMode}
                                  onclick={(event) => runRecordAction(event, "role.revoke", fields, `Remove ${label} from this account?`)}>{label}</button>
                        {/if}
                      {/each}
                    </div>
                  {/each}
                </div>
              </td>
              <td>
                <time datetime={Number.isNaN(createdAt.getTime()) ? undefined : createdAt.toISOString()}
                      title={Number.isNaN(createdAt.getTime()) ? undefined : createdAt.toLocaleString()}>
                  {formatCreatedAt(account.createdAt)}
                </time>
              </td>
              <td hidden={viewerMode}>
                <div class="resource-actions">
                  <ActionForm id={nicknameFormId} className="resource-edit-form" action="account.nickname" emptyAction="account.clearNickname">
                    <input type="hidden" name="accountId" value={account.id}>
                    <button class="small-button" type="submit" hidden={viewerMode}>Save</button>
                  </ActionForm>
                  <button class="quiet-button small-button" type="button" data-merge-account-id={account.id} hidden={viewerMode}
                          disabled={viewerMode || accounts.length < 2}
                          title={accounts.length < 2 ? "At least two users are required to merge." : undefined}
                          onclick={(event) => { event.stopPropagation(); onMergeAccount(account.id); }}>Merge</button>
                  <button class="quiet-button small-button destructive-button record-action" type="button" hidden={viewerMode}
                          data-action="account.delete" data-fields={JSON.stringify({ accountId: account.id })}
                          data-confirm={`Permanently delete account ${account.nickname || account.id}? Its linked identities and roles will be removed.`}
                          disabled={viewerMode}
                          onclick={(event) => runRecordAction(event, "account.delete", { accountId: account.id },
                            `Permanently delete account ${account.nickname || account.id}? Its linked identities and roles will be removed.`)}>Delete</button>
                </div>
              </td>
            </tr>
            {/each}
          {:else if loaded}
            <tr><td colspan="6" class="muted">{accounts.length ? "No matching users." : "No users have been created."}</td></tr>
          {:else}
            <tr><td colspan="6" class="muted">Loading users…</td></tr>
          {/if}
          {#if accountDraftOpen && !viewerMode}
            <tr class="draft-row">
              <td class="muted">New user</td>
              <td>
                <ActionForm className="resource-edit-form" action="account.create" draftKind="account">
                  <input class="resource-edit-input" type="text" name="nickname" aria-label="Nickname" maxlength="32">
                  <button class="small-button" type="submit">Create</button>
                  <button class="quiet-button small-button" type="button" data-cancel-draft="account" onclick={cancelAccountDraft}>Cancel</button>
                </ActionForm>
              </td>
              <td class="muted">0</td>
              <td class="muted">Add after creating</td>
              <td class="muted">—</td>
              <td hidden={viewerMode}></td>
            </tr>
          {/if}
        </tbody>
      </DataTable>
    </Panel>
  </div>
</Page>