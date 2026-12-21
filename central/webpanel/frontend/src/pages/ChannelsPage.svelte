<script lang="ts">
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<section id="view-channels" class="view" class:active aria-label="Channels" hidden={!active}>
  <div class="resource-grid single-resource-grid">
    <Panel title="Channels" titleId="channels-title">
      {#snippet actions()}
        <div class="heading-actions resource-heading-actions"><input type="search" data-table-search="#channels" placeholder="Search channels" aria-label="Search channels"><button class="quiet-button" type="button" data-create-resource="channel">Create channel</button></div>
      {/snippet}
      <div class="table-scroll"><table class="scope-resource-table"><thead><tr><th>Scope</th><th>Channel ID</th><th>Display name</th><th data-actions-column>Actions</th></tr></thead><tbody id="channels"><tr><td colspan="4" class="muted">Loading channels…</td></tr></tbody></table></div>
    </Panel>
  </div>
</section>