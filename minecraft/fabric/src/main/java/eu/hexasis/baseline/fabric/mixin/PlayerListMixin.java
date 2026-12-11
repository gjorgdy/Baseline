package eu.hexasis.baseline.fabric.mixin;

import eu.hexasis.baseline.fabric.Entrypoint;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@Inject(method = "canPlayerLogin", at = @At("RETURN"), cancellable = true, remap = false)
	private void baseline$checkWhitelist(
			SocketAddress address, NameAndId nameAndId, CallbackInfoReturnable<Component> callback) {
		if (!Entrypoint.isBaselineLoginCheckEnabled()) {
			return;
		}
		Component denial = Entrypoint.whitelistDenial(nameAndId.name(), nameAndId.id());
		if (callback.getReturnValue() == null && denial != null) {
			callback.setReturnValue(denial);
		}
	}
}