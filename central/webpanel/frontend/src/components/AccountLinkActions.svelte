<script lang="ts">
  const platformLabels: Record<string, string> = {
    discord: "Discord",
    minecraft: "Minecraft",
    hytale: "Hytale"
  };

  let { account, link, viewerMode, onRecordAction } = $props<{
    account: any;
    link: any;
    viewerMode: boolean;
    onRecordAction: (action: string, fields: Record<string, string>, confirmation?: string) => void;
  }>();
  let platformName = $derived(platformLabels[link.platform] || link.platform);

  function unlink(event: MouseEvent) {
    event.stopPropagation();
    onRecordAction("account.unlink", {
      accountId: account.id,
      platform: link.platform,
      externalId: link.externalId
    }, `Remove ${platformName} identity ${link.externalId} from account ${account.id}?`);
  }
</script>

<td hidden={viewerMode}>
  <div class="resource-actions">
    <button class="quiet-button small-button record-action" type="button" data-action="account.unlink"
            data-fields={JSON.stringify({ accountId: account.id, platform: link.platform, externalId: link.externalId })}
            data-confirm={`Remove ${platformName} identity ${link.externalId} from account ${account.id}?`}
            disabled={viewerMode} hidden={viewerMode} onclick={unlink}>Unlink</button>
  </div>
</td>