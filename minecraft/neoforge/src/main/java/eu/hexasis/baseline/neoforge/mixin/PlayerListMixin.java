package eu.hexasis.baseline.neoforge.mixin;

import com.mojang.authlib.GameProfile;
import eu.hexasis.baseline.minecraft.chat.PlayerLifecycleMessage;
import eu.hexasis.baseline.neoforge.Entrypoint;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	@ModifyVariable(method = "broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 0)
	private Component baseline$formatVanillaLifecycleMessage(Component message) {
		return PlayerLifecycleMessage.formatVanillaMessage(message);
	}

	@Inject(method = "canPlayerLogin", at = @At("RETURN"), cancellable = true)
	private void baseline$checkWhitelist(
			SocketAddress address, GameProfile profile, CallbackInfoReturnable<Component> callback) {
		Component denial = Entrypoint.whitelistDenial(profile.getName(), profile.getId());
		if (callback.getReturnValue() == null && denial != null) {
			callback.setReturnValue(denial);
		}
	}
}