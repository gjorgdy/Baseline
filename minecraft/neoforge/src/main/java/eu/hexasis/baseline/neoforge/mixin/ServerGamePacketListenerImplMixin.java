package eu.hexasis.baseline.neoforge.mixin;

import eu.hexasis.baseline.shared.api.BaselineApi;
import eu.hexasis.baseline.shared.chat.MessageUtils;
import eu.hexasis.baseline.neoforge.BookNicknameUpdater;
import eu.hexasis.baseline.neoforge.Entrypoint;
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
			FilteredText title, List<FilteredText> pages, int inventorySlot, CallbackInfo callback) {
		BookNicknameUpdater.tagSignedBook(player, inventorySlot);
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
