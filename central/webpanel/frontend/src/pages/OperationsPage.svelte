<script lang="ts">
  import Page from "../components/Page.svelte";
  import Panel from "../components/Panel.svelte";

  let { active, channels, globalChannel, messageChannel, eventChannel, onChannelChange } = $props<{
    active: boolean;
    channels: any[];
    globalChannel: string;
    messageChannel: string;
    eventChannel: string;
    onChannelChange: (action: "chat.say" | "event.broadcast", channel: string) => void;
  }>();

  const channelOptions = $derived([...new Set([globalChannel, ...channels.map(channel => channel.reference)])]);
</script>

<Page viewId="view-operations" title="Operations" {active}>
  <div class="management-grid">
    <Panel title="Send message">
      <form class="action-form operation-form" data-action="chat.say"><label>Channel<select name="channel" value={channelOptions.includes(messageChannel) ? messageChannel : globalChannel} onchange={(event) => onChannelChange("chat.say", event.currentTarget.value)} required>{#each channelOptions as channel (channel)}<option value={channel}>{channel}</option>{/each}</select></label><label>Message<textarea name="message" rows="4" maxlength="2000" required></textarea></label><button type="submit">Send message</button></form>
    </Panel>
    <Panel title="Broadcast event">
      <form class="action-form operation-form" data-action="event.broadcast"><label>Event type<select name="type" required><option value="join">Join</option><option value="leave">Leave</option><option value="death">Death</option><option value="advancement">Advancement</option></select></label><label>Channel<select name="channel" value={channelOptions.includes(eventChannel) ? eventChannel : globalChannel} onchange={(event) => onChannelChange("event.broadcast", event.currentTarget.value)} required>{#each channelOptions as channel (channel)}<option value={channel}>{channel}</option>{/each}</select></label><label>Event details<textarea name="details" rows="4" required></textarea></label><button type="submit">Broadcast event</button></form>
    </Panel>
  </div>
</Page>