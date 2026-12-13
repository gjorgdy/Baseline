package eu.hexasis.baseline.neoforge.mixin;

import eu.hexasis.baseline.neoforge.Entrypoint;
import eu.hexasis.baseline.shared.chat.MessageUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
	@Redirect(method = "lambda$award$2", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
					+ "Lnet/minecraft/network/chat/Component;Z)V"), remap = false)
	private void baseline$formatVanillaAdvancementMessage(
			PlayerList playerList, Component message, boolean overlay) {
		playerList.broadcastSystemMessage(
				MessageUtils.prependPipeToVanillaEvent(message, Entrypoint.advancementEventColorValue()), overlay);
	}
}