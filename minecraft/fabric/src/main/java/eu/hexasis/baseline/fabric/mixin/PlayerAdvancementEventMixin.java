package eu.hexasis.baseline.fabric.mixin;

import eu.hexasis.baseline.fabric.BaselineFabricMod;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementEventMixin {
	@Shadow(remap = false)
	private ServerPlayer player;

	@Inject(method = "award", at = @At("RETURN"), remap = false)
	private void baseline$publishEarnedAdvancement(
			AdvancementHolder advancement, String criterionName, CallbackInfoReturnable<Boolean> callback) {
		if (callback.getReturnValue()
				&& player.getAdvancements().getOrStartProgress(advancement).isDone()) {
			BaselineFabricMod.onAdvancementGranted(player, advancement);
		}
	}
}
