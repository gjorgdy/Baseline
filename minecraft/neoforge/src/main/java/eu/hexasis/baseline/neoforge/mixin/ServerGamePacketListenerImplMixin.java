package eu.hexasis.baseline.neoforge.mixin;

import eu.hexasis.baseline.neoforge.BookNicknameUpdater;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
	@Shadow(remap = false)
	@Final
	private ServerPlayer player;

	@Inject(method = "signBook", at = @At("RETURN"), remap = false)
	private void baseline$tagSignedBook(
			FilteredText title, List<FilteredText> pages, int inventorySlot, CallbackInfo callback) {
		BookNicknameUpdater.tagSignedBook(player, inventorySlot);
	}
}
