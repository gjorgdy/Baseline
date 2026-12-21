<script lang="ts">
  import type { Snippet } from "svelte";

  let {
    id,
    action,
    className = "action-form",
    draftKind,
    emptyAction,
    hidden = false,
    viewerHide = false,
    roleSelection = false,
    minecraftLinkDraft = false,
    unofficialPlatformLinkDraft = false,
    children
  } = $props<{
    id?: string;
    action: string;
    className?: string;
    draftKind?: string;
    emptyAction?: string;
    hidden?: boolean;
    viewerHide?: boolean;
    roleSelection?: boolean;
    minecraftLinkDraft?: boolean;
    unofficialPlatformLinkDraft?: boolean;
    children: Snippet;
  }>();

  function submitAction(event: SubmitEvent) {
    event.preventDefault();
    event.stopPropagation();
    document.dispatchEvent(new CustomEvent("baseline-admin-submit-action", {
      detail: { form: event.currentTarget }
    }));
  }
</script>

<form
  {id}
  class={className}
  {hidden}
  data-action={action}
  data-draft-kind={draftKind}
  data-empty-action={emptyAction}
  data-viewer-hide={viewerHide ? "" : undefined}
  data-role-selection={roleSelection ? "" : undefined}
  data-minecraft-link-draft={minecraftLinkDraft ? "" : undefined}
  data-unofficial-platform-link-draft={unofficialPlatformLinkDraft ? "" : undefined}
  onsubmit={submitAction}
>
  {@render children()}
</form>