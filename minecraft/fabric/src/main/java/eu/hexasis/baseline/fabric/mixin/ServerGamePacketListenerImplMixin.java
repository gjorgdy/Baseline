package eu.hexasis.baseline.fabric.mixin;

import eu.hexasis.baseline.shared.api.BaselineApi;
import eu.hexasis.baseline.fabric.BookNicknameUpdater;
import eu.hexasis.baseline.fabric.Entrypoint;
import eu.hexasis.baseline.shared.chat.MessageUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {

	@Shadow(remap = false)
	public ServerPlayer player;

	@Inject(method = "signBook", at = @At("RETURN"), remap = false)
	private void baseline$tagSignedBook(
			FilteredText title, List<FilteredText> contents, int slot, CallbackInfo callback) {
		BookNicknameUpdater.tagSignedBook(player, slot);
	}

	@Redirect(method = "removePlayerFromWorld()V", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
					+ "Lnet/minecraft/network/chat/Component;Z)V"), remap = false)
	private void baseline$removePlayerFromWorld(
			PlayerList playerList, Component message, boolean overlay) {
		Component formattedMessage = MessageUtils.formatLeave(
				Entrypoint.createHoverablePlayerName(
						BaselineApi.getDisplayNameString(player), BaselineApi.getColor(player)),
				Entrypoint.leaveEventColorValue());
		playerList.broadcastSystemMessage(formattedMessage, overlay);
	}
}
