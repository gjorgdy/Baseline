<script lang="ts">
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active } = $props<{ active: boolean }>();
</script>

<Page viewId="view-operations" title="Operations" {active}>
  <div class="management-grid">
    <Panel title="Send message">
      <form class="action-form operation-form" data-action="chat.say"><label>Channel<select name="channel" required><option value="">Loading channels…</option></select></label><label>Message<textarea name="message" rows="4" maxlength="2000" required></textarea></label><button type="submit">Send message</button></form>
    </Panel>
    <Panel title="Broadcast event">
      <form class="action-form operation-form" data-action="event.broadcast"><label>Event type<select name="type" required><option value="join">Join</option><option value="leave">Leave</option><option value="death">Death</option><option value="advancement">Advancement</option></select></label><label>Channel<select name="channel" required><option value="">Loading channels…</option></select></label><label>Event details<textarea name="details" rows="4" required></textarea></label><button type="submit">Broadcast event</button></form>
    </Panel>
  </div>
</Page>