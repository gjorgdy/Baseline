package eu.hexasis.baseline.fabric.mixin;

import com.mojang.authlib.GameProfile;
import eu.hexasis.baseline.client.nickname.NicknameRegistry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Player.class)
abstract class PlayerNicknameMixin {
	@Unique
	private GameProfile baseline$sourceProfile;
	@Unique
	private GameProfile baseline$nicknameProfile;
	@Unique
	private String baseline$nickname;

	@Inject(method = "getGameProfile", at = @At("RETURN"), cancellable = true, remap = false)
	private void baseline$applyNickname(CallbackInfoReturnable<GameProfile> callback) {
		GameProfile profile = callback.getReturnValue();
		NicknameRegistry.setOriginalUsername(profile.id(), profile.name());
		String nickname = NicknameRegistry.nicknameFor(profile.id());
		if (nickname == null || nickname.equals(profile.name())) {
			return;
		}
		if (baseline$sourceProfile != profile || !nickname.equals(baseline$nickname)) {
			baseline$sourceProfile = profile;
			baseline$nickname = nickname;
			baseline$nicknameProfile = new GameProfile(profile.id(), nickname, profile.properties());
		}
		callback.setReturnValue(baseline$nicknameProfile);
	}

	@Inject(method = "getName", at = @At("RETURN"), cancellable = true, remap = false)
	private void baseline$applyNicknameToName(CallbackInfoReturnable<Component> callback) {
		Player player = (Player) (Object) this;
		String nickname = NicknameRegistry.nicknameFor(player.getUUID());
		String name = nickname == null ? callback.getReturnValue().getString() : nickname;
		callback.setReturnValue(Component.literal(name).withStyle(style ->
				style.withColor(NicknameRegistry.roleColorValueFor(player.getUUID()))));
	}

	@Inject(method = "getPlainTextName", at = @At("RETURN"), cancellable = true, remap = false)
	private void baseline$applyNicknameToPlainTextName(CallbackInfoReturnable<String> callback) {
		String nickname = NicknameRegistry.nicknameFor(((Player) (Object) this).getUUID());
		if (nickname != null) {
			callback.setReturnValue(nickname);
		}
	}
}
