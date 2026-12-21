<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-discord" class="view" class:active aria-label="Mappings" hidden={!active}>
  <div class="resource-grid single-resource-grid">
    <div class="discord-mapping-list">
      <Panel title="Channel mappings" titleId="channel-mappings-title">
        {#snippet actions()}
          <div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#channel-mappings" placeholder="Search channel mappings" aria-label="Search channel mappings"><button class="quiet-button" type="button" data-create-resource="channel-mapping">Create mapping</button></div>
        {/snippet}
        <div class="table-scroll"><table class="discord-mapping-table"><thead><tr><th>Channel</th><th>Discord channel ID</th><th data-actions-column>Actions</th></tr></thead><tbody id="channel-mappings"><tr><td colspan="3" class="muted">Loading mappings…</td></tr></tbody></table></div>
      </Panel>
      <Panel title="Role mappings" titleId="role-mappings-title">
        {#snippet actions()}
          <div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#discord-role-mappings" placeholder="Search role mappings" aria-label="Search role mappings"><button class="quiet-button" type="button" data-create-resource="role-mapping">Create mapping</button></div>
        {/snippet}
        <div class="table-scroll"><table class="discord-mapping-table"><thead><tr><th>Role</th><th>Discord role ID</th><th data-actions-column>Actions</th></tr></thead><tbody id="discord-role-mappings"><tr><td colspan="3" class="muted">Loading mappings…</td></tr></tbody></table></div>
      </Panel>
    </div>
  </div>
</section>