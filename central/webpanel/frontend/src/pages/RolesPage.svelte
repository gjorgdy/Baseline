<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-roles" class="view" class:active aria-label="Roles" hidden={!active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Defined roles" titleId="defined-roles-title">
      {#snippet actions()}
        <div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#roles" placeholder="Search roles" aria-label="Search roles"><button class="quiet-button" type="button" data-create-resource="role">Create role</button></div>
      {/snippet}
      <div class="table-scroll"><table class="scope-resource-table"><thead><tr><th>Scope</th><th>Role ID</th><th>Display name</th><th>Color</th><th>Priority</th><th>Parent role</th><th data-actions-column>Actions</th></tr></thead><tbody id="roles"><tr><td colspan="7" class="muted">Loading roles…</td></tr></tbody></table></div>
    </Panel>
    <Panel title="Role tree" titleId="role-tree-title" panelClass="role-hierarchy-card">
      <div id="role-hierarchy" class="role-tree-container" aria-live="polite"><p class="empty-state">Loading role hierarchy…</p></div>
    </Panel>
  </div>
</section>