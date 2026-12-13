package eu.hexasis.baseline.fabric;

import eu.hexasis.baseline.fabric.mixin.PlayerAdvancementsMixin;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.Redirect;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PlayerAdvancementsMixinTest {
	@Test
	@Tag("TestID=VCS-UT-MSG-007")
	void redirectsVanillaAdvancementBroadcastFromAwardDisplayLambda() throws ReflectiveOperationException {
		assertNotNull(PlayerAdvancements.class.getDeclaredMethod(
				"lambda$award$0", AdvancementHolder.class, DisplayInfo.class));
		var handler = PlayerAdvancementsMixin.class.getDeclaredMethod(
				"baseline$formatVanillaAdvancementMessage",
				PlayerList.class, Component.class, boolean.class);
		Redirect redirect = handler.getAnnotation(Redirect.class);

		assertNotNull(redirect);
		assertArrayEquals(new String[]{"lambda$award$0"}, redirect.method());
	}
}