package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import eu.hexasis.baseline.client.chat.ImagePreview;
import eu.hexasis.baseline.client.chat.MediaPreviewHitboxes;
import eu.hexasis.baseline.client.image.UploadProcessor;
import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.client.mention.MentionCompletion;
import eu.hexasis.baseline.client.mention.MentionSelection;
import eu.hexasis.baseline.neoforge.ImageSharing;
import eu.hexasis.baseline.neoforge.LegacyCursor;
import eu.hexasis.baseline.neoforge.MediaViewerScreen;
import eu.hexasis.baseline.neoforge.ScreenshotShareScreen;
import eu.hexasis.baseline.protocol.BaselineUser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Final;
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
	@Shadow @Final private EditBox input;
	@Unique private final MentionSelection baseline$mentionSelection = new MentionSelection();

	@Inject(method = "keyPressed(III)Z", at = @At("HEAD"), cancellable = true)
	private void baseline$handleMentionCompletion(int keyCode, int scanCode, int modifiers,
			CallbackInfoReturnable<Boolean> callback) {
		List<BaselineUser> suggestions = baseline$mentionSuggestions();
		if (suggestions.isEmpty()) {
			return;
		}
		if (keyCode == InputConstants.KEY_TAB) {
			BaselineUser selectedUser = baseline$mentionSelection.selected();
			String currentText = input.getValue();
			int currentCursor = input.getCursorPosition();
			int completedCursor = MentionCompletion.cursorAfterCompletion(currentText, currentCursor, selectedUser);
			input.setValue(MentionCompletion.complete(currentText, currentCursor, selectedUser));
			input.setCursorPosition(completedCursor);
			baseline$mentionSelection.dismiss(input.getValue(), completedCursor);
			callback.setReturnValue(true);
		} else if (keyCode == InputConstants.KEY_UP || keyCode == InputConstants.KEY_DOWN) {
			baseline$mentionSelection.move(keyCode == InputConstants.KEY_UP ? -1 : 1);
			callback.setReturnValue(true);
		}
	}

	@Inject(method = "render", at = @At("TAIL"))
	private void baseline$renderMentionSuggestions(
			GuiGraphics graphics, int mouseX, int mouseY, float delta, CallbackInfo callback) {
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
			graphics.drawString(minecraft.font, "@" + suggestions.get(row).displayName(),
					panelX + 5, panelY + row * rowHeight + 2, 0xFFFFFFFF, true);
		}
	}

	@Unique
	private List<BaselineUser> baseline$mentionSuggestions() {
		return baseline$mentionSelection.update(input.getValue(), input.getCursorPosition());
	}

	@Inject(method = "keyPressed(III)Z", at = @At("HEAD"), cancellable = true)
	private void baseline$pasteClipboardImage(int keyCode, int scanCode, int modifiers,
			CallbackInfoReturnable<Boolean> callback) {
		if (keyCode != InputConstants.KEY_V
				|| (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) == 0
				|| !UploadProcessor.clipboardContainsImage()) {
			return;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		ImageSharing.openClipboardImageShare(
				(ChatScreen) (Object) this, caption, () -> input.setValue(""));
		callback.setReturnValue(true);
	}

	@Inject(method = "removed", at = @At("HEAD"))
	private void baseline$resetCursor(CallbackInfo callback) {
		LegacyCursor.setPointingHand(false);
	}

	@Inject(method = "mouseClicked(DDI)Z", at = @At("HEAD"), cancellable = true)
	private void baseline$openMediaViewer(double mouseX, double mouseY, int button,
			CallbackInfoReturnable<Boolean> callback) {
		if (button != 0) {
			return;
		}
		if (baseline$openScreenshotShareAction(mouseX, mouseY)) {
			callback.setReturnValue(true);
			return;
		}
		String url = MediaPreviewHitboxes.findUrl(mouseX, mouseY);
		if (url != null) {
			ConfirmLinkScreen.confirmLinkNow((ChatScreen) (Object) this, URI.create(url), false);
			callback.setReturnValue(true);
			return;
		}
		ImagePreview preview = MediaPreviewHitboxes.find(mouseX, mouseY);
		if (preview != null) {
			Minecraft.getInstance().setScreen(new MediaViewerScreen((ChatScreen) (Object) this, preview));
			callback.setReturnValue(true);
		}
	}

	@Unique
	private boolean baseline$openScreenshotShareAction(double mouseX, double mouseY) {
		Minecraft minecraft = Minecraft.getInstance();
		Style hoveredStyle = minecraft.gui.getChat().getClickedComponentStyleAt(mouseX, mouseY);
		if (hoveredStyle == null || hoveredStyle.getClickEvent() == null
				|| hoveredStyle.getClickEvent().getAction() != ClickEvent.Action.OPEN_URL) {
			return false;
		}
		URI uri;
		try {
			uri = URI.create(hoveredStyle.getClickEvent().getValue());
		} catch (IllegalArgumentException exception) {
			return false;
		}
		if (!"baseline".equals(uri.getScheme()) || !"share".equals(uri.getHost())) {
			return false;
		}
		String token = uri.getPath();
		Path screenshot = token == null ? null : ScreenshotShareState.screenshotForShareToken(
				token.startsWith("/") ? token.substring(1) : token);
		if (screenshot == null) {
			return true;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		minecraft.setScreen(new ScreenshotShareScreen((Screen) (Object) this,
				screenshot, caption, () -> input.setValue("")));
		return true;
	}
}