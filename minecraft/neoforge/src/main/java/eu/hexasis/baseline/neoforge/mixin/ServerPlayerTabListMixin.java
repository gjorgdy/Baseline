package eu.hexasis.baseline.neoforge.mixin;

import eu.hexasis.baseline.client.nickname.NicknameRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerTabListMixin {
	@Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true, remap = false)
	private void baseline$applyRoleColorToTabList(CallbackInfoReturnable<Component> callback) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		if (!NicknameRegistry.roleColorFor(player.getUUID()).equals("#FFFFFF")) {
			callback.setReturnValue(player.getName());
		}
	}
}
