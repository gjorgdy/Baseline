<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-accounts" class="view" class:active aria-label="Users" hidden={!active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Users">
      {#snippet actions()}
        <div class="heading-actions resource-heading-actions"><input id="account-filter" type="search" data-table-search="#accounts" data-clear-query-params="user search" placeholder="Search users" aria-label="Search users"><button class="quiet-button" type="button" data-create-resource="account">Create user</button></div>
      {/snippet}
      <div class="table-scroll"><table class="account-identity-table">
        <thead><tr><th>Account ID</th><th>Nickname</th><th>Links</th><th>Roles</th><th>Created</th><th data-actions-column>Actions</th></tr></thead>
        <tbody id="accounts"><tr><td colspan="6" class="muted">Loading users…</td></tr></tbody>
      </table></div>
    </Panel>
  </div>
</section>