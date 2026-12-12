package eu.hexasis.baseline.fabric;

import eu.hexasis.baseline.minecraft.chat.PlayerLifecycleMessage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class PlayerLifecycleMessageTest {
	@Test
	@Tag("TestID=VCS-UT-LIF-001")
	void formatsVanillaJoinAndLeaveMessagesWithGreyTextAndCappedRoleColor() {
		Component joined = PlayerLifecycleMessage.formatVanillaMessage(Component.translatable(
				"multiplayer.player.joined",
				Component.literal("Alex").withStyle(style -> style.withColor(0xFF0000))));
		Component left = PlayerLifecycleMessage.formatVanillaMessage(Component.translatable(
				"multiplayer.player.left",
				Component.literal("Alex").withStyle(style -> style.withColor(0xFF0000))));

		assertEquals("Alex joined the game", joined.getString());
		assertEquals("Alex left the game", left.getString());
		assertEquals(0xD42B2B, joined.getStyle().getColor().getValue());
		assertEquals(0xAAAAAA, joined.getSiblings().getFirst().getStyle().getColor().getValue());
		assertEquals(0xD42B2B, left.getStyle().getColor().getValue());
		assertEquals(0xAAAAAA, left.getSiblings().getFirst().getStyle().getColor().getValue());
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-004")
	void omitsFormerUsernameFromLifecycleMessages() {
		String annotatedName = "Jordy (formerly known as Gjorgdy)";
		Component vanillaJoin = PlayerLifecycleMessage.formatVanillaMessage(Component.translatable(
				"multiplayer.player.joined", Component.literal(annotatedName)));
		Component vanillaLeave = PlayerLifecycleMessage.formatVanillaMessage(Component.translatable(
				"multiplayer.player.left", Component.literal(annotatedName)));
		Component baselineJoin = PlayerLifecycleMessage.formatJoin(annotatedName, 0xFFFFFF);
		Component baselineLeave = PlayerLifecycleMessage.formatLeave(annotatedName, 0xFFFFFF);

		assertEquals("Jordy joined the game", vanillaJoin.getString());
		assertEquals("Jordy left the game", vanillaLeave.getString());
		assertEquals("Jordy joined the game", baselineJoin.getString());
		assertEquals("Jordy left the game", baselineLeave.getString());
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-005")
	void formatsLiteralFirstJoinMessageWithoutFormerUsername() {
		Component message = Component.literal("Jordy (formerly known as Gjorgdy) joined the game");

		Component formatted = PlayerLifecycleMessage.formatVanillaMessage(message);

		assertEquals("Jordy joined the game", formatted.getString());
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-003")
	void wrapsVanillaLifecycleBroadcastCallsOnTheServer() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.fabric.mixin.PlayerListMixin", false,
				getClass().getClassLoader());
		Redirect injection = mixin
				.getDeclaredMethod("baseline$formatVanillaLifecycleMessage",
						PlayerList.class, Component.class, boolean.class)
				.getAnnotation(Redirect.class);

		assertNotNull(injection);
		assertArrayEquals(
				new String[]{"placeNewPlayer", "remove"},
				injection.method());
		assertEquals("INVOKE", injection.at()[0].value());
		assertEquals(
				"Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
						+ "Lnet/minecraft/network/chat/Component;Z)V",
				injection.at()[0].target());
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-002")
	void formatsBaselineJoinAndLeaveWithTheSameColors() {
		Component joined = PlayerLifecycleMessage.formatJoin("Alex", 0xFF0000);
		Component left = PlayerLifecycleMessage.formatLeave("Alex", 0xFF0000);

		assertEquals("Alex joined the game", joined.getString());
		assertEquals("Alex left the game", left.getString());
		assertEquals(0xD42B2B, joined.getStyle().getColor().getValue());
		assertEquals(0xAAAAAA, joined.getSiblings().getFirst().getStyle().getColor().getValue());
		assertEquals(0xD42B2B, left.getStyle().getColor().getValue());
		assertEquals(0xAAAAAA, left.getSiblings().getFirst().getStyle().getColor().getValue());
	}
}