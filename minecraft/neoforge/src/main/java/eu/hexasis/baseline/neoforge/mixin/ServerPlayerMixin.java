package eu.hexasis.baseline.neoforge.mixin;

import eu.hexasis.baseline.neoforge.BookNicknameUpdater;
import eu.hexasis.baseline.client.nickname.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.OptionalInt;

@Mixin(ServerPlayer.class)
abstract class ServerPlayerMixin {
	@Inject(method = "openMenu", at = @At("RETURN"), remap = false)
	private void baseline$refreshBooksOnMenuOpen(
			MenuProvider menuProvider, CallbackInfoReturnable<OptionalInt> callback) {
		BookNicknameUpdater.refreshInventory((ServerPlayer) (Object) this);
	}

	@Inject(method = "take", at = @At("RETURN"), remap = false)
	private void baseline$refreshBooksOnPickup(Entity item, int count, CallbackInfo callback) {
		BookNicknameUpdater.refreshInventory((ServerPlayer) (Object) this);
	}

	@Inject(method = "getTabListDisplayName", at = @At("RETURN"), cancellable = true, remap = false)
	private void baseline$applyRoleColorToTabList(CallbackInfoReturnable<Component> callback) {
		ServerPlayer player = (ServerPlayer) (Object) this;
		if (!Registry.roleColorFor(player.getUUID()).equals("#FFFFFF")) {
			callback.setReturnValue(player.getName());
		}
	}
}
