package eu.hexasis.baseline.neoforge.mixin;

import com.mojang.authlib.GameProfile;
import eu.hexasis.baseline.neoforge.BaselineNeoForgeMod;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

@Mixin(PlayerList.class)
public abstract class PlayerWhitelistMixin {
	@Inject(method = "canPlayerLogin", at = @At("RETURN"), cancellable = true)
	private void baseline$checkWhitelist(
			SocketAddress address, GameProfile profile, CallbackInfoReturnable<Component> callback) {
		if (callback.getReturnValue() == null) {
			Component denial = BaselineNeoForgeMod.whitelistDenial(profile.getName(), profile.getId());
			if (denial != null) {
				callback.setReturnValue(denial);
			}
		}
	}
}