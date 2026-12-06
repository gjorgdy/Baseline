package eu.hexasis.baseline.fabric.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import eu.hexasis.baseline.client.chat.ChatImagePreview;
import eu.hexasis.baseline.client.chat.ChatMediaPreviewHitboxes;
import eu.hexasis.baseline.client.image.ImageUploadProcessor;
import eu.hexasis.baseline.client.image.ScreenshotShareState;
import eu.hexasis.baseline.fabric.BaselineFabricImageSharing;
import eu.hexasis.baseline.fabric.MediaViewerScreen;
import eu.hexasis.baseline.fabric.ScreenshotShareScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.URI;
import java.nio.file.Path;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Shadow(remap = false) protected EditBox input;

	@Inject(method = "keyPressed(Lnet/minecraft/client/input/KeyEvent;)Z", at = @At("HEAD"),
			cancellable = true, remap = false)
	private void baseline$pasteClipboardImage(KeyEvent event, CallbackInfoReturnable<Boolean> callback) {
		if (!event.isPaste()
				|| !ImageUploadProcessor.clipboardContainsImage()) {
			return;
		}
		String caption = input.getValue().isBlank() ? null : input.getValue();
		BaselineFabricImageSharing.openClipboardImageShare(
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
		String url = ChatMediaPreviewHitboxes.findUrl(event.x(), event.y());
		if (url != null) {
			ConfirmLinkScreen.confirmLinkNow((ChatScreen) (Object) this, URI.create(url), false);
			callback.setReturnValue(true);
			return;
		}
		ChatImagePreview preview = ChatMediaPreviewHitboxes.find(event.x(), event.y());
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