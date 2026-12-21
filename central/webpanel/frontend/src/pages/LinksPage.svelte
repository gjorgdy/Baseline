<script lang="ts">
  import CollapsiblePanel from "../components/CollapsiblePanel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-links" class="view" class:active aria-label="Links" hidden={!active}>
  <div class="resource-grid single-resource-grid">
    <div class="link-user-filter-control page-filter-panel">
      <label for="link-user-filter">Filter links by user</label>
      <select id="link-user-filter" data-filter-clear data-clear-query-params="user"><option value="">All users</option></select>
    </div>
    <CollapsiblePanel title="Discord links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <span class="heading-actions"><input type="search" data-table-search="#discord-account-links" placeholder="Search Discord links" aria-label="Search Discord links"><button class="quiet-button" type="button" data-create-resource="account-link-discord">Create link</button></span>
      {/snippet}
        <div class="table-scroll"><table class="account-identity-table">
          <thead><tr><th>User</th><th>Discord username</th><th>Discord user ID</th><th data-actions-column>Actions</th></tr></thead>
          <tbody id="discord-account-links"><tr><td colspan="4" class="muted">Loading Discord links…</td></tr></tbody>
        </table></div>
    </CollapsiblePanel>
    <CollapsiblePanel title="Minecraft links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <span class="heading-actions"><input type="search" data-table-search="#minecraft-account-links" placeholder="Search Minecraft links" aria-label="Search Minecraft links"><button class="quiet-button" type="button" data-create-resource="account-link-minecraft">Create link</button></span>
      {/snippet}
        <div class="table-scroll"><table class="account-identity-table">
          <thead><tr><th>User</th><th>Minecraft username</th><th>Minecraft UUID</th><th data-actions-column>Actions</th></tr></thead>
          <tbody id="minecraft-account-links"><tr><td colspan="4" class="muted">Loading Minecraft links…</td></tr></tbody>
        </table></div>
    </CollapsiblePanel>
    <CollapsiblePanel title="Hytale links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <span class="heading-actions"><input type="search" data-table-search="#hytale-account-links" placeholder="Search Hytale links" aria-label="Search Hytale links"><button class="quiet-button" type="button" data-create-resource="account-link-hytale">Create link</button></span>
      {/snippet}
        <div class="table-scroll"><table class="account-identity-table">
          <thead><tr><th>User</th><th>Hytale username</th><th>Hytale UUID</th><th data-actions-column>Actions</th></tr></thead>
          <tbody id="hytale-account-links"><tr><td colspan="4" class="muted">Loading Hytale links…</td></tr></tbody>
        </table></div>
    </CollapsiblePanel>
    <CollapsiblePanel title="Unofficial platform links" panelClass="link-panel" summaryClass="link-panel-summary" contentClass="link-panel-content" open>
      {#snippet actions()}
        <span class="heading-actions"><input type="search" data-table-search="#other-platform-account-links" placeholder="Search platform links" aria-label="Search unofficial platform links"><button class="quiet-button" type="button" data-create-resource="account-link-unofficial">Create link</button></span>
      {/snippet}
        <div class="table-scroll"><table class="account-identity-table other-platform-account-table">
          <thead><tr><th>User</th><th>Platform</th><th>External ID</th><th data-actions-column>Actions</th></tr></thead>
          <tbody id="other-platform-account-links"><tr><td colspan="4" class="muted">Loading unofficial platform links…</td></tr></tbody>
        </table></div>
    </CollapsiblePanel>
  </div>
</section>