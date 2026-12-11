package eu.hexasis.baseline.fabric.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.MediaPreviewHitboxes;
import eu.hexasis.baseline.client.image.UploadProcessor;
import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.client.mention.MentionCompletion;
import eu.hexasis.baseline.client.mention.MentionSelection;
import eu.hexasis.baseline.fabric.ImageSharing;
import eu.hexasis.baseline.fabric.MediaViewerScreen;
import eu.hexasis.baseline.fabric.ScreenshotShareScreen;
import eu.hexasis.baseline.protocol.BaselineUser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Shadow(remap = false) protected EditBox input;
	@Unique private final MentionSelection baseline$mentionSelection = new MentionSelection();

	@Inject(method = "keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z", at = @At("HEAD"),
			cancellable = true, remap = false)
	private void baseline$handleMentionCompletion(KeyEvent event, CallbackInfoReturnable<Boolean> callback) {
		List<BaselineUser> suggestions = baseline$mentionSuggestions();
		if (suggestions.isEmpty()) {
			return;
		}
		if (event.key() == InputConstants.KEY_TAB) {
			BaselineUser selectedUser = baseline$mentionSelection.selected();
			String currentText = input.getValue();
			int currentCursor = input.getCursorPosition();
			int completedCursor = MentionCompletion.cursorAfterCompletion(currentText, currentCursor, selectedUser);
			input.setValue(MentionCompletion.complete(currentText, currentCursor, selectedUser));
			input.setCursorPosition(completedCursor);
			baseline$mentionSelection.dismiss(input.getValue(), completedCursor);
			callback.setReturnValue(true);
		} else if (event.key() == InputConstants.KEY_UP || event.key() == InputConstants.KEY_DOWN) {
			baseline$mentionSelection.move(event.key() == InputConstants.KEY_UP ? -1 : 1);
			callback.setReturnValue(true);
		}
	}

	@Inject(method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V",
			at = @At("TAIL"), remap = false)
	private void baseline$renderMentionSuggestions(
			GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta, CallbackInfo callback) {
		List<BaselineUser> suggestions = baseline$mentionSuggestions();
		if (suggestions.isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		int rowHeight = 12;
		int visibleRows = Math.min(6, suggestions.size());
		int panelWidth = suggestions.stream().limit(visibleRows)
				.mapToInt(user -> minecraft.font.width("@" + user.displayName())).max().orElse(0) + 10;
		int panelHeight = visibleRows * rowHeight;
		int panelX = Math.max(2, Math.min(input.getX(), minecraft.getWindow().getGuiScaledWidth() - panelWidth - 2));
		int panelY = Math.max(2, input.getY() - panelHeight - 4);
		graphics.fill(panelX, panelY, panelX + panelWidth, panelY + panelHeight, 0xE6101218);
		for (int row = 0; row < visibleRows; row++) {
			if (row == baseline$mentionSelection.selectedIndex()) {
				graphics.fill(panelX + 1, panelY + row * rowHeight, panelX + panelWidth - 1,
						panelY + (row + 1) * rowHeight, 0xFF3A5068);
			}
			graphics.text(minecraft.font, "@" + suggestions.get(row).displayName(),
					panelX + 5, panelY + row * rowHeight + 2, 0xFFFFFFFF, true);
		}
	}

	@Unique
	private List<BaselineUser> baseline$mentionSuggestions() {
		return baseline$mentionSelection.update(input.getValue(), input.getCursorPosition());
	}

	@Inject(method = "keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z", at = @At("HEAD"),
			cancellable = true, remap = false)
	private void baseline$pasteClipboardImage(KeyEvent event, CallbackInfoReturnable<Boolean> callback) {
		if (!event.isPaste()
				|| !UploadProcessor.clipboardContainsImage()) {
			return;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		ImageSharing.openClipboardImageShare(
				(ChatScreen) (Object) this, caption, () -> input.setValue(""));
		callback.setReturnValue(true);
	}

	@Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
			at = @At("HEAD"), cancellable = true, remap = false)
	private void baseline$openMediaViewer(MouseButtonEvent event, boolean doubleClick,
			CallbackInfoReturnable<Boolean> callback) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return;
		}
		String url = MediaPreviewHitboxes.findUrl(event.x(), event.y());
		if (url != null) {
			ConfirmLinkScreen.confirmLinkNow((ChatScreen) (Object) this, URI.create(url), false);
			callback.setReturnValue(true);
			return;
		}
		ImagePreview preview = MediaPreviewHitboxes.find(event.x(), event.y());
		if (preview != null) {
			Minecraft.getInstance().gui.setScreen(new MediaViewerScreen((ChatScreen) (Object) this, preview));
			callback.setReturnValue(true);
		}
	}

	@Inject(method = "handleComponentClicked(Lnet/minecraft/network/chat/Style;Z)Z",
			at = @At("HEAD"), cancellable = true, remap = false)
	private void baseline$openScreenshotShareLink(Style style, boolean includeInsertion,
			CallbackInfoReturnable<Boolean> callback) {
		if (!(style.getClickEvent() instanceof ClickEvent.OpenUrl openUrl)) {
			return;
		}
		URI uri = openUrl.uri();
		if (!"baseline".equals(uri.getScheme()) || !"share".equals(uri.getHost())) {
			return;
		}
		String token = uri.getPath();
		Path screenshot = token == null ? null : ScreenshotShareState.screenshotForShareToken(
				token.startsWith("/") ? token.substring(1) : token);
		if (screenshot != null) {
			String caption = input.getValue().isBlank() ? null : input.getValue();
			Minecraft.getInstance().gui.setScreen(new ScreenshotShareScreen(
					(ChatScreen) (Object) this, screenshot, caption, () -> input.setValue("")));
		}
		callback.setReturnValue(true);
	}
}