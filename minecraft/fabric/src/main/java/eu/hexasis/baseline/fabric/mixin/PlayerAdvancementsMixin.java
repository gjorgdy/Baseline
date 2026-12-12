package eu.hexasis.baseline.fabric.mixin;

import eu.hexasis.baseline.client.chat.AdvancementCompletionPolicy;
import eu.hexasis.baseline.fabric.Entrypoint;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
	@Shadow(remap = false)
	private ServerPlayer player;
	@Unique
	private boolean baseline$advancementWasCompleteBeforeAward;

	@Inject(method = "award", at = @At("HEAD"), remap = false)
	private void baseline$captureAdvancementState(
			AdvancementHolder advancement, String criterionName, CallbackInfo callback) {
		baseline$advancementWasCompleteBeforeAward =
				player.getAdvancements().getOrStartProgress(advancement).isDone();
	}

	@Inject(method = "award", at = @At("RETURN"), remap = false)
	private void baseline$publishEarnedAdvancement(
			AdvancementHolder advancement, String criterionName, CallbackInfoReturnable<Boolean> callback) {
		if (AdvancementCompletionPolicy.shouldPublishNewlyCompletedEvent(
				callback.getReturnValue(), baseline$advancementWasCompleteBeforeAward,
				player.getAdvancements().getOrStartProgress(advancement).isDone())) {
			Entrypoint.onAdvancementGranted(player, advancement);
		}
	}
}
