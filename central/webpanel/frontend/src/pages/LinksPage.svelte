<script lang="ts">
  import { onMount, tick } from "svelte";
  import CollapsiblePanel from "../components/CollapsiblePanel.svelte";
  import DataTable from "../components/DataTable.svelte";
  import Page from "../components/Page.svelte";
  import ResourceTableActions from "../components/ResourceTableActions.svelte";
  import ActionForm from "../components/ActionForm.svelte";

  const platforms = ["discord", "minecraft", "hytale"] as const;
  const platformLabels = { discord: "Discord", minecraft: "Minecraft", hytale: "Hytale" };
  const recognizedPlatforms = new Set(platforms);
  let {
    active,
    accounts,
    selectedAccountId,
    viewerMode,
    onFilterUser,
    openView,
    onRecordAction
  } = $props<{
    active: boolean;
    accounts: any[];
    selectedAccountId: string;
    viewerMode: boolean;
    onFilterUser: (accountId: string) => void;
    openView: (page: string, context?: { accountId?: string; accountSearch?: string }) => void;
    onRecordAction: (action: string, fields: Record<string, string>, confirmation?: string) => void;
  }>();
  let draftPlatforms = $state<string[]>([]);
  let searchTerms = $state<Record<string, string>>({ discord: "", minecraft: "", hytale: "", unofficial: "" });

  const selectedAccounts = $derived(accounts.filter(account => !selectedAccountId || account.id === selectedAccountId));
  const rowsByPlatform = $derived.by(() => {
    const rows: Record<string, any[]> = { discord: [], minecraft: [], hytale: [], unofficial: [] };
    selectedAccounts.forEach(account => account.links.forEach(link => {
      const platform = recognizedPlatforms.has(link.platform) ? link.platform : "unofficial";
      rows[platform].push({ account, link });
    }));
    return rows;
  });

  onMount(() => {
    const onDraftChange = event => {
      const platform = event.detail.kind.replace("account-link-", "");
      if (event.detail.visible) {
        if (!draftPlatforms.includes(platform)) draftPlatforms = [...draftPlatforms, platform];
      } else {
        removeDraft(platform);
      }
    };
    const onActionCompleted = event => {
      if (!event.detail.succeeded || !event.detail.draftKind?.startsWith("account-link-")) return;
      removeDraft(event.detail.draftKind.replace("account-link-", ""));
    };
    document.addEventListener("baseline-admin-link-draft-change", onDraftChange);
    document.addEventListener("baseline-admin-action-completed", onActionCompleted);
    return () => {
      document.removeEventListener("baseline-admin-link-draft-change", onDraftChange);
      document.removeEventListener("baseline-admin-action-completed", onActionCompleted);
    };
  });

  function draftFormId(platform: string) {
    return `account-link-draft-${platform}`;
  }

  async function createLinkDraft(platform: string) {
    if (viewerMode || draftPlatforms.includes(platform)) return;
    draftPlatforms = [...draftPlatforms, platform];
    await tick();
    document.querySelector<HTMLElement>(`[form="${draftFormId(platform)}"]`)?.focus();
  }

  function removeDraft(platform: string) {
    draftPlatforms = draftPlatforms.filter(item => item !== platform);
  }

  function cancelLinkDraft(event: MouseEvent, platform: string) {
    event.stopPropagation();
    removeDraft(platform);
  }

  function visibleRows(platform: string) {
    const query = searchTerms[platform].trim().toLowerCase();
    return rowsByPlatform[platform].filter(({ account, link }) => !query ||
      [account.id, account.nickname, link.platform, link.username, link.externalId]
        .join(" ").toLowerCase().includes(query));
  }

  function linkUserLabel(account: any) {
    return account.nickname || "—";
  }

  function filterUser(event: MouseEvent, account: any) {
    event.stopPropagation();
    onFilterUser(account.id);
  }

  function gotoUser(event: MouseEvent, account: any) {
    event.stopPropagation();
    openView("accounts", { accountId: account.id, accountSearch: account.nickname || account.id });
  }

  function unlink(event: MouseEvent, account: any, link: any) {
    event.stopPropagation();
    onRecordAction("account.unlink", { accountId: account.id, platform: link.platform, externalId: link.externalId },
      `Remove ${link.platform} identity ${link.externalId} from account ${account.id}?`);
  }

  function emptyLinkMessage(platform: string) {
    const label = platform === "unofficial" ? "unofficial platform" : platformLabels[platform];
    return selectedAccountId ? `No ${label} links for the selected user.` : `No ${label} links configured.`;
  }

  function updateMinecraftRequirements(event: Event) {
    const changedInput = event.currentTarget as HTMLInputElement;
    const form = changedInput.form;
    if (!form) return;
    const username = form.elements.namedItem("minecraftUsername") as HTMLInputElement;
    const uuid = form.elements.namedItem("externalId") as HTMLInputElement;
    const hasUsername = Boolean(username.value.trim());
    const hasUuid = Boolean(uuid.value.trim());
    username.required = !hasUuid;
    uuid.required = !hasUsername;
    username.setCustomValidity(hasUsername && hasUuid ? "Enter either a Minecraft username or UUID, not both." : "");
    uuid.setCustomValidity("");
  }
</script>

<Page viewId="view-links" title="Links" {active}>
  <div class="resource-grid single-resource-grid">
    <div class="link-user-filter-control page-filter-panel">
      <label for="link-user-filter">Filter links by user</label>
      <div class="filter-control-with-clear">
        <select id="link-user-filter" data-filter-clear value={selectedAccountId}
                onchange={(event) => onFilterUser(event.currentTarget.value)}>
          <option value="">All users</option>
          {#each accounts as account (account.id)}
            <option value={account.id}>{account.nickname || "Unnamed"} ({account.id})</option>
          {/each}
        </select>
        <button class="quiet-button filter-clear-button" type="button" data-filter-clear-button
                aria-label="Clear links user filter" title="Clear links user filter"
                onclick={(event) => { event.stopPropagation(); onFilterUser(""); }}>
          <svg viewBox="0 0 16 16" aria-hidden="true" focusable="false"><path d="M4 4l8 8M12 4l-8 8" fill="none" stroke="currentColor" stroke-width="1.5" stroke-linecap="round" /></svg>
        </button>
      </div>
    </div>
    <CollapsiblePanel title="Discord links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#discord-account-links" searchPlaceholder="Search Discord links" searchLabel="Search Discord links" createResource="account-link-discord" createLabel="Create link" bind:searchValue={searchTerms.discord} onCreate={() => createLinkDraft("discord")} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
        <DataTable tableClass="account-identity-table">
          {#snippet header()}
            <tr><th>User</th><th>Discord username</th><th>Discord user ID</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
          {/snippet}
          <tbody id="discord-account-links">
            {#each visibleRows("discord") as { account, link } (`${account.id}-${link.externalId}`)}
              <tr data-account-id={account.id}>
                <td class="link-user-cell">
                  <span class="link-account-nickname" title={account.id}>{linkUserLabel(account)}</span>
                  <span class="link-account-actions">
                    <button class="link-account-action-button" type="button" data-link-filter-account-id={account.id}
                            aria-label={`Filter links for ${linkUserLabel(account)}`} title={`Filter links for ${linkUserLabel(account)}`}
                            onclick={(event) => filterUser(event, account)}>
                      <svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M4 5h16l-6.5 7.5v5L10.5 20v-7.5L4 5z" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
                    </button>
                    <button class="link-account-action-button" type="button" data-account-view="accounts" data-account-id={account.id} data-account-search={account.nickname || account.id}
                            aria-label={`Go to user ${linkUserLabel(account)}`} title={`Go to user ${linkUserLabel(account)}`}
                            onclick={(event) => gotoUser(event, account)}>
                      <svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg>
                    </button>
                  </span>
                </td>
                <td class={link.username ? "" : "muted"}>{link.username || "—"}</td>
                <td class="account-link-id-cell"><span class="identity">{link.externalId}</span></td>
                <td hidden={viewerMode}><div class="resource-actions"><button class="quiet-button small-button record-action" type="button"
                    data-action="account.unlink" data-fields={JSON.stringify({ accountId: account.id, platform: link.platform, externalId: link.externalId })}
                    data-confirm={`Remove Discord identity ${link.externalId} from account ${account.id}?`} disabled={viewerMode} hidden={viewerMode}
                    onclick={(event) => unlink(event, account, link)}>Unlink</button></div></td>
              </tr>
            {:else}
              <tr data-link-empty data-platform-name="Discord"><td colspan="4" class="muted">{emptyLinkMessage("discord")}</td></tr>
            {/each}
            {#if draftPlatforms.includes("discord") && !viewerMode}
              <tr class="draft-row">
                <td><select class="resource-edit-input" name="accountId" form={draftFormId("discord")} required aria-label="Account"><option value="">Select account</option>{#each accounts as account (account.id)}<option value={account.id}>{account.nickname || "Unnamed"} ({account.id})</option>{/each}</select></td>
                <td class="muted">—</td>
                <td><input class="resource-edit-input" name="externalId" form={draftFormId("discord")} aria-label="Discord user ID" inputmode="numeric" maxlength="24" pattern="[0-9]{1,24}" required></td>
                <td hidden={viewerMode}><div class="resource-actions"><ActionForm id={draftFormId("discord")} className="resource-edit-form" action="account.link" draftKind="account-link-discord"><input type="hidden" name="platform" value="discord"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="account-link-discord" onclick={(event) => cancelLinkDraft(event, "discord")}>Cancel</button></div></td>
              </tr>
            {/if}
          </tbody>
        </DataTable>
    </CollapsiblePanel>
    <CollapsiblePanel title="Minecraft links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#minecraft-account-links" searchPlaceholder="Search Minecraft links" searchLabel="Search Minecraft links" createResource="account-link-minecraft" createLabel="Create link" bind:searchValue={searchTerms.minecraft} onCreate={() => createLinkDraft("minecraft")} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
        <DataTable tableClass="account-identity-table">
          {#snippet header()}
            <tr><th>User</th><th>Minecraft username</th><th>Minecraft UUID</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
          {/snippet}
          <tbody id="minecraft-account-links">
            {#each visibleRows("minecraft") as { account, link } (`${account.id}-${link.externalId}`)}
              <tr data-account-id={account.id}>
                <td class="link-user-cell"><span class="link-account-nickname" title={account.id}>{linkUserLabel(account)}</span><span class="link-account-actions">
                  <button class="link-account-action-button" type="button" data-link-filter-account-id={account.id} aria-label={`Filter links for ${linkUserLabel(account)}`} title={`Filter links for ${linkUserLabel(account)}`} onclick={(event) => filterUser(event, account)}><svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M4 5h16l-6.5 7.5v5L10.5 20v-7.5L4 5z" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg></button>
                  <button class="link-account-action-button" type="button" data-account-view="accounts" data-account-id={account.id} data-account-search={account.nickname || account.id} aria-label={`Go to user ${linkUserLabel(account)}`} title={`Go to user ${linkUserLabel(account)}`} onclick={(event) => gotoUser(event, account)}><svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg></button>
                </span></td>
                <td class={link.username ? "" : "muted"}>{link.username || "—"}</td><td class="account-link-id-cell"><span class="identity">{link.externalId}</span></td>
                <td hidden={viewerMode}><div class="resource-actions"><button class="quiet-button small-button record-action" type="button" data-action="account.unlink" data-fields={JSON.stringify({ accountId: account.id, platform: link.platform, externalId: link.externalId })} data-confirm={`Remove Minecraft identity ${link.externalId} from account ${account.id}?`} disabled={viewerMode} hidden={viewerMode} onclick={(event) => unlink(event, account, link)}>Unlink</button></div></td>
              </tr>
            {:else}<tr data-link-empty data-platform-name="Minecraft"><td colspan="4" class="muted">{emptyLinkMessage("minecraft")}</td></tr>{/each}
            {#if draftPlatforms.includes("minecraft") && !viewerMode}
              <tr class="draft-row">
                <td><select class="resource-edit-input" name="accountId" form={draftFormId("minecraft")} required aria-label="Account"><option value="">Select account</option>{#each accounts as account (account.id)}<option value={account.id}>{account.nickname || "Unnamed"} ({account.id})</option>{/each}</select></td>
                <td><input class="resource-edit-input" name="minecraftUsername" form={draftFormId("minecraft")} aria-label="Minecraft username" minlength="3" maxlength="16" pattern="[A-Za-z0-9_]{3,16}" oninput={updateMinecraftRequirements}></td>
                <td><input class="resource-edit-input" name="externalId" form={draftFormId("minecraft")} aria-label="Minecraft UUID" maxlength="36" pattern="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}" oninput={updateMinecraftRequirements}></td>
                <td hidden={viewerMode}><div class="resource-actions"><ActionForm id={draftFormId("minecraft")} className="resource-edit-form" action="account.link" draftKind="account-link-minecraft" minecraftLinkDraft><input type="hidden" name="platform" value="minecraft"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="account-link-minecraft" onclick={(event) => cancelLinkDraft(event, "minecraft")}>Cancel</button></div></td>
              </tr>
            {/if}
          </tbody>
        </DataTable>
    </CollapsiblePanel>
    <CollapsiblePanel title="Hytale links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#hytale-account-links" searchPlaceholder="Search Hytale links" searchLabel="Search Hytale links" createResource="account-link-hytale" createLabel="Create link" bind:searchValue={searchTerms.hytale} onCreate={() => createLinkDraft("hytale")} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
        <DataTable tableClass="account-identity-table">
          {#snippet header()}
            <tr><th>User</th><th>Hytale username</th><th>Hytale UUID</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
          {/snippet}
          <tbody id="hytale-account-links">
            {#each visibleRows("hytale") as { account, link } (`${account.id}-${link.externalId}`)}
              <tr data-account-id={account.id}><td class="link-user-cell"><span class="link-account-nickname" title={account.id}>{linkUserLabel(account)}</span><span class="link-account-actions">
                <button class="link-account-action-button" type="button" data-link-filter-account-id={account.id} aria-label={`Filter links for ${linkUserLabel(account)}`} title={`Filter links for ${linkUserLabel(account)}`} onclick={(event) => filterUser(event, account)}><svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M4 5h16l-6.5 7.5v5L10.5 20v-7.5L4 5z" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg></button>
                <button class="link-account-action-button" type="button" data-account-view="accounts" data-account-id={account.id} data-account-search={account.nickname || account.id} aria-label={`Go to user ${linkUserLabel(account)}`} title={`Go to user ${linkUserLabel(account)}`} onclick={(event) => gotoUser(event, account)}><svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg></button>
              </span></td><td class={link.username ? "" : "muted"}>{link.username || "—"}</td><td class="account-link-id-cell"><span class="identity">{link.externalId}</span></td>
                <td hidden={viewerMode}><div class="resource-actions"><button class="quiet-button small-button record-action" type="button" data-action="account.unlink" data-fields={JSON.stringify({ accountId: account.id, platform: link.platform, externalId: link.externalId })} data-confirm={`Remove Hytale identity ${link.externalId} from account ${account.id}?`} disabled={viewerMode} hidden={viewerMode} onclick={(event) => unlink(event, account, link)}>Unlink</button></div></td>
              </tr>
            {:else}<tr data-link-empty data-platform-name="Hytale"><td colspan="4" class="muted">{emptyLinkMessage("hytale")}</td></tr>{/each}
            {#if draftPlatforms.includes("hytale") && !viewerMode}
              <tr class="draft-row">
                <td><select class="resource-edit-input" name="accountId" form={draftFormId("hytale")} required aria-label="Account"><option value="">Select account</option>{#each accounts as account (account.id)}<option value={account.id}>{account.nickname || "Unnamed"} ({account.id})</option>{/each}</select></td>
                <td class="muted">—</td>
                <td><input class="resource-edit-input" name="externalId" form={draftFormId("hytale")} aria-label="Hytale UUID" maxlength="36" pattern="[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}" required></td>
                <td hidden={viewerMode}><div class="resource-actions"><ActionForm id={draftFormId("hytale")} className="resource-edit-form" action="account.link" draftKind="account-link-hytale"><input type="hidden" name="platform" value="hytale"><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="account-link-hytale" onclick={(event) => cancelLinkDraft(event, "hytale")}>Cancel</button></div></td>
              </tr>
            {/if}
          </tbody>
        </DataTable>
    </CollapsiblePanel>
    <CollapsiblePanel title="Unofficial platform links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <ResourceTableActions element="span" actionsClass="heading-actions" searchTarget="#other-platform-account-links" searchPlaceholder="Search platform links" searchLabel="Search unofficial platform links" createResource="account-link-unofficial" createLabel="Create link" bind:searchValue={searchTerms.unofficial} onCreate={() => createLinkDraft("unofficial")} createDisabled={viewerMode} createHidden={viewerMode} />
      {/snippet}
        <DataTable tableClass="account-identity-table other-platform-account-table">
          {#snippet header()}
            <tr><th>User</th><th>Platform</th><th>External ID</th><th data-actions-column hidden={viewerMode}>Actions</th></tr>
          {/snippet}
          <tbody id="other-platform-account-links">
            {#each visibleRows("unofficial") as { account, link } (`${account.id}-${link.platform}-${link.externalId}`)}
              <tr data-account-id={account.id}><td class="link-user-cell"><span class="link-account-nickname" title={account.id}>{linkUserLabel(account)}</span><span class="link-account-actions">
                <button class="link-account-action-button" type="button" data-link-filter-account-id={account.id} aria-label={`Filter links for ${linkUserLabel(account)}`} title={`Filter links for ${linkUserLabel(account)}`} onclick={(event) => filterUser(event, account)}><svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M4 5h16l-6.5 7.5v5L10.5 20v-7.5L4 5z" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg></button>
                <button class="link-account-action-button" type="button" data-account-view="accounts" data-account-id={account.id} data-account-search={account.nickname || account.id} aria-label={`Go to user ${linkUserLabel(account)}`} title={`Go to user ${linkUserLabel(account)}`} onclick={(event) => gotoUser(event, account)}><svg aria-hidden="true" viewBox="0 0 24 24" width="10" height="10"><path d="M14 4h6v6M20 4 11 13M18 13v6a1 1 0 0 1-1-1V7a1 1 0 0 1 1-1h6" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" /></svg></button>
              </span></td><td>{link.platform}</td><td class="account-link-id-cell"><span class="identity">{link.externalId}</span></td>
                <td hidden={viewerMode}><div class="resource-actions"><button class="quiet-button small-button record-action" type="button" data-action="account.unlink" data-fields={JSON.stringify({ accountId: account.id, platform: link.platform, externalId: link.externalId })} data-confirm={`Remove ${link.platform} identity ${link.externalId} from account ${account.id}?`} disabled={viewerMode} hidden={viewerMode} onclick={(event) => unlink(event, account, link)}>Unlink</button></div></td>
              </tr>
            {:else}<tr data-link-empty data-platform-name="unofficial platform"><td colspan="4" class="muted">{emptyLinkMessage("unofficial")}</td></tr>{/each}
            {#if draftPlatforms.includes("unofficial") && !viewerMode}
              <tr class="draft-row">
                <td><select class="resource-edit-input" name="accountId" form={draftFormId("unofficial")} required aria-label="Account"><option value="">Select account</option>{#each accounts as account (account.id)}<option value={account.id}>{account.nickname || "Unnamed"} ({account.id})</option>{/each}</select></td>
                <td><input class="resource-edit-input" name="platform" form={draftFormId("unofficial")} aria-label="Platform ID" title="Use lowercase kebab case, for example: third-party" maxlength="128" pattern="[a-z0-9]+(-[a-z0-9]+)*" required></td>
                <td><input class="resource-edit-input" name="externalId" form={draftFormId("unofficial")} aria-label="External ID" maxlength="256" required></td>
                <td hidden={viewerMode}><div class="resource-actions"><ActionForm id={draftFormId("unofficial")} className="resource-edit-form" action="account.link" draftKind="account-link-unofficial" unofficialPlatformLinkDraft><button class="small-button" type="submit">Create</button></ActionForm><button class="quiet-button small-button" type="button" data-cancel-draft="account-link-unofficial" onclick={(event) => cancelLinkDraft(event, "unofficial")}>Cancel</button></div></td>
              </tr>
            {/if}
          </tbody>
        </DataTable>
    </CollapsiblePanel>
  </div>
</Page>