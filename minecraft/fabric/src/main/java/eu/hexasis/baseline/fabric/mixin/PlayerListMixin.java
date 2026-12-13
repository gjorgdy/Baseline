package eu.hexasis.baseline.fabric.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import eu.hexasis.baseline.shared.api.BaselineApi;
import eu.hexasis.baseline.fabric.Entrypoint;
import eu.hexasis.baseline.shared.chat.MessageUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {

	@Redirect(method = "placeNewPlayer(Lnet/minecraft/network/Connection;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/network/CommonListenerCookie;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
					+ "Lnet/minecraft/network/chat/Component;Z)V"), remap = false)
	private void baseline$placeNewPlayer(
			PlayerList playerList, Component message, boolean overlay, @Local(argsOnly = true, name = "player") ServerPlayer player) {
		Component formattedMessage = MessageUtils.formatJoin(
				Entrypoint.createHoverablePlayerName(
						BaselineApi.getDisplayNameString(player), BaselineApi.getColor(player)),
				Entrypoint.joinEventColorValue());
		playerList.broadcastSystemMessage(formattedMessage, overlay);
	}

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