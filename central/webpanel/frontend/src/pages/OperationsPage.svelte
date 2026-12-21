<script lang="ts">
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";
  import ActionForm from "../components/ActionForm.svelte";

  let { active, channels, globalChannel, messageChannel, eventChannel, onChannelChange, viewerMode } = $props<{
    active: boolean;
    channels: any[];
    globalChannel: string;
    messageChannel: string;
    eventChannel: string;
    onChannelChange: (action: "chat.say" | "event.broadcast", channel: string) => void;
    viewerMode: boolean;
  }>();

  const channelOptions = $derived([...new Set([globalChannel, ...channels.map(channel => channel.reference)])]);
</script>

<Page viewId="view-operations" title="Operations" {active}>
  <div class="management-grid">
    <Panel title="Send message">
      <ActionForm className="action-form operation-form" action="chat.say"><label>Channel<select name="channel" value={channelOptions.includes(messageChannel) ? messageChannel : globalChannel} onchange={(event) => onChannelChange("chat.say", event.currentTarget.value)} required disabled={viewerMode}>{#each channelOptions as channel (channel)}<option value={channel}>{channel}</option>{/each}</select></label><label>Message<textarea name="message" rows="4" maxlength="2000" required disabled={viewerMode}></textarea></label><button type="submit" disabled={viewerMode}>Send message</button></ActionForm>
    </Panel>
    <Panel title="Broadcast event">
      <ActionForm className="action-form operation-form" action="event.broadcast"><label>Event type<select name="type" required disabled={viewerMode}><option value="join">Join</option><option value="leave">Leave</option><option value="death">Death</option><option value="advancement">Advancement</option></select></label><label>Channel<select name="channel" value={channelOptions.includes(eventChannel) ? eventChannel : globalChannel} onchange={(event) => onChannelChange("event.broadcast", event.currentTarget.value)} required disabled={viewerMode}>{#each channelOptions as channel (channel)}<option value={channel}>{channel}</option>{/each}</select></label><label>Event details<textarea name="details" rows="4" required disabled={viewerMode}></textarea></label><button type="submit" disabled={viewerMode}>Broadcast event</button></ActionForm>
    </Panel>
  </div>
</Page>