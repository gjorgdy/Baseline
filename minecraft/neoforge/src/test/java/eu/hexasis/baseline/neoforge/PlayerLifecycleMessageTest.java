package eu.hexasis.baseline.neoforge;

import eu.hexasis.baseline.minecraft.chat.PlayerLifecycleMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlayerLifecycleMessageTest {
	private static final int ROLE_COLOR = 0xD42B2B;

	@Test
	@Tag("TestID=VCS-UT-LIF-006")
	void formatsVanillaJoinWithBaselineIdentityAndRoleColor() {
		Component message = Component.translatable("multiplayer.player.joined", Component.literal("OtherPlayer"));

		Component formatted = PlayerLifecycleMessage.formatVanillaMessage(message, "Alex", ROLE_COLOR);

		assertLifecycleMessage(formatted, "multiplayer.player.joined", "Alex", 0x00FF00);
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-007")
	void formatsVanillaLeaveWithBaselineIdentityAndRoleColor() {
		Component message = Component.translatable("multiplayer.player.left", Component.literal("OtherPlayer"));

		Component formatted = PlayerLifecycleMessage.formatVanillaMessage(message, "Alex", ROLE_COLOR);

		assertLifecycleMessage(formatted, "multiplayer.player.left", "Alex", 0xFFFF00);
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-008")
	void leavesUnrelatedMessagesUnchanged() {
		Component message = Component.translatable("multiplayer.player.chat", Component.literal("Alex"));

		Component formatted = PlayerLifecycleMessage.formatVanillaMessage(message, "Alex", ROLE_COLOR);

		assertSame(message, formatted);
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-009")
	void redirectsVanillaLifecycleBroadcastsForJoinAndLeave() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.PlayerListMixin", false,
				getClass().getClassLoader());
		var handler = mixin.getDeclaredMethod("baseline$formatVanillaLifecycleMessage",
				PlayerList.class, Component.class, boolean.class, ServerPlayer.class);
		Redirect redirect = handler.getAnnotation(Redirect.class);

		assertNotNull(redirect);
		assertArrayEquals(new String[]{"placeNewPlayer", "remove"}, redirect.method());
		At injectionPoint = redirect.at();
		assertEquals("INVOKE", injectionPoint.value());
		assertEquals("Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
				+ "Lnet/minecraft/network/chat/Component;Z)V", injectionPoint.target());
		assertEquals(ServerPlayer.class, handler.getParameterTypes()[3]);
	}

	private static void assertLifecycleMessage(
			Component message, String translationKey, String playerName, int prefixColor) {
		assertEquals(Component.literal("| ").getContents(), message.getContents());
		assertEquals(prefixColor, message.getStyle().getColor().getValue());
		Component lifecycleText = message.getSiblings().getFirst();
		TranslatableContents contents = assertInstanceOf(TranslatableContents.class, lifecycleText.getContents());
		assertEquals(translationKey, contents.getKey());
		assertEquals(0xAAAAAA, lifecycleText.getStyle().getColor().getValue());
		Component name = (Component) contents.getArgs()[0];
		assertEquals(Component.literal(playerName).withColor(ROLE_COLOR), name);
	}
}