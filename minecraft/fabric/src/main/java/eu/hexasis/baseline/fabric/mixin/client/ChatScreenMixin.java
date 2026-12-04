package eu.hexasis.baseline.fabric.mixin.client;

import com.mojang.blaze3d.platform.InputConstants;
import eu.hexasis.baseline.client.ChatImagePreview;
import eu.hexasis.baseline.client.ChatMediaPreviewHitboxes;
import eu.hexasis.baseline.fabric.MediaViewerScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
	@Inject(method = "mouseClicked(Lnet/minecraft/client/input/MouseButtonEvent;Z)Z",
			at = @At("HEAD"), cancellable = true, remap = false)
	private void baseline$openMediaViewer(MouseButtonEvent event, boolean doubleClick,
			CallbackInfoReturnable<Boolean> callback) {
		if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
			return;
		}
		ChatImagePreview preview = ChatMediaPreviewHitboxes.find(event.x(), event.y());
		if (preview != null) {
			Minecraft.getInstance().gui.setScreen(new MediaViewerScreen((ChatScreen) (Object) this, preview));
			callback.setReturnValue(true);
		}
	}
}