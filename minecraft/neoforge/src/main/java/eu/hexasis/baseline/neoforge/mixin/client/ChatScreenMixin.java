package eu.hexasis.baseline.neoforge.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import eu.hexasis.baseline.client.chat.ChatImagePreview;
import eu.hexasis.baseline.client.chat.ChatMediaPreviewHitboxes;
import eu.hexasis.baseline.client.image.ImageUploadProcessor;
import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.neoforge.BaselineNeoForgeImageSharing;
import eu.hexasis.baseline.neoforge.LegacyCursor;
import eu.hexasis.baseline.neoforge.MediaViewerScreen;
import eu.hexasis.baseline.neoforge.ScreenshotShareScreen;
import net.minecraft.client.Minecraft;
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

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Shadow @Final private EditBox input;

	@Inject(method = "keyPressed(III)Z", at = @At("HEAD"), cancellable = true)
	private void baseline$pasteClipboardImage(int keyCode, int scanCode, int modifiers,
			CallbackInfoReturnable<Boolean> callback) {
		if (keyCode != InputConstants.KEY_V
				|| (modifiers & (GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SUPER)) == 0
				|| !ImageUploadProcessor.clipboardContainsImage()) {
			return;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		BaselineNeoForgeImageSharing.openClipboardImageShare(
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
		String url = ChatMediaPreviewHitboxes.findUrl(mouseX, mouseY);
		if (url != null) {
			ConfirmLinkScreen.confirmLinkNow((ChatScreen) (Object) this, URI.create(url), false);
			callback.setReturnValue(true);
			return;
		}
		ChatImagePreview preview = ChatMediaPreviewHitboxes.find(mouseX, mouseY);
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