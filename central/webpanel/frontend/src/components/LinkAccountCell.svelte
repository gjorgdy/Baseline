<script lang="ts">
  let { account, onFilterUser, openView } = $props<{
    account: any;
    onFilterUser: (accountId: string) => void;
    openView: (page: string, context?: { accountId?: string; accountSearch?: string }) => void;
  }>();

  function filterUser(event: MouseEvent) {
    event.stopPropagation();
    onFilterUser(account.id);
  }

  function gotoUser(event: MouseEvent) {
    event.stopPropagation();
    openView("accounts", { accountId: account.id, accountSearch: account.nickname || account.id });
  }
</script>

<td class="link-user-cell">
  <span class="link-account-nickname" title={account.id}>{account.nickname || "—"}</span>
  <span class="link-account-actions">
    <button class="link-account-action-button" type="button" data-link-filter-account-id={account.id}
            aria-label={`Filter links for ${account.nickname || "—"}`} title={`Filter links for ${account.nickname || "—"}`}
            onclick={filterUser}>
      <svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10">
        <path d="M4 5h16l-6.5 7.5v5L10.5 20v-7.5L4 5z" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
    </button>
    <button class="link-account-action-button" type="button" data-account-view="accounts"
            data-account-id={account.id} data-account-search={account.nickname || account.id}
            aria-label={`Go to user ${account.nickname || "—"}`} title={`Go to user ${account.nickname || "—"}`}
            onclick={gotoUser}>
      <svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10">
        <path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" />
      </svg>
    </button>
  </span>
</td>