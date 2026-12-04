package eu.hexasis.baseline.neoforge.mixin.client;

import eu.hexasis.baseline.client.ChatImagePreview;
import eu.hexasis.baseline.client.ChatMediaPreviewHitboxes;
import eu.hexasis.baseline.neoforge.LegacyCursor;
import eu.hexasis.baseline.neoforge.MediaViewerScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
abstract class ChatScreenMixin {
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
		ChatImagePreview preview = ChatMediaPreviewHitboxes.find(mouseX, mouseY);
		if (preview != null) {
			Minecraft.getInstance().setScreen(new MediaViewerScreen((ChatScreen) (Object) this, preview));
			callback.setReturnValue(true);
		}
	}
}