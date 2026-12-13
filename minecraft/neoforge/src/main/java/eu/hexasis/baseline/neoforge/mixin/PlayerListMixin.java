package eu.hexasis.baseline.neoforge.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import eu.hexasis.baseline.api.BaselineApi;
import eu.hexasis.baseline.minecraft.chat.PlayerLifecycleMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {

	@Redirect(method = "placeNewPlayer(Lnet/minecraft/network/Connection;Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/server/network/CommonListenerCookie;)V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
					+ "Lnet/minecraft/network/chat/Component;Z)V"), remap = false)
	private void baseline$placeNewPlayer(
			PlayerList playerList, Component message, boolean overlay, @Local(argsOnly = true, name = "p_11263_") ServerPlayer player) {
		Component formattedMessage = PlayerLifecycleMessage.formatJoin(
				BaselineApi.getDisplayNameString(player),
				BaselineApi.getColor(player)
		);
		playerList.broadcastSystemMessage(formattedMessage, overlay);
	}

}