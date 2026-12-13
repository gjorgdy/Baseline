package eu.hexasis.baseline.neoforge;

import com.mojang.authlib.GameProfile;
import eu.hexasis.baseline.minecraft.chat.MessageUtils;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.net.SocketAddress;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MessageUtilsTest {
	private static final int ROLE_COLOR = 0xD42B2B;
	private static final int JOIN_EVENT_COLOR = 0x12AB34;
	private static final int LEAVE_EVENT_COLOR = 0x56789A;

	@Test
	@Tag("TestID=VCS-UT-MSG-001")
	void formatsJoinWithBaselineIdentityAndConfiguredEventColor() {
		Component formatted = MessageUtils.formatJoin("Alex", ROLE_COLOR, JOIN_EVENT_COLOR);

		assertLifecycleMessage(formatted, "multiplayer.player.joined", "Alex", JOIN_EVENT_COLOR);
	}

	@Test
	@Tag("TestID=VCS-UT-MSG-002")
	void formatsLeaveWithBaselineIdentityAndConfiguredEventColor() {
		Component formatted = MessageUtils.formatLeave("Alex", ROLE_COLOR, LEAVE_EVENT_COLOR);

		assertLifecycleMessage(formatted, "multiplayer.player.left", "Alex", LEAVE_EVENT_COLOR);
	}

	@Test
	@Tag("TestID=VCS-UT-MSG-003")
	void prependsPipeWithConfiguredColorWithoutChangingComponent() {
		Component component = Component.literal("Server started").withColor(0xAAAAAA);

		Component formatted = MessageUtils.prependPipe(component, JOIN_EVENT_COLOR);

		assertEquals(Component.literal("| ").getContents(), formatted.getContents());
		assertEquals(JOIN_EVENT_COLOR, formatted.getStyle().getColor().getValue());
		assertEquals(component, formatted.getSiblings().getFirst());
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-009")
	void redirectsLeaveBroadcastFromDisconnectHandler() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.ServerGamePacketListenerImplMixin", false,
				getClass().getClassLoader());
		var handler = mixin.getDeclaredMethod("baseline$removePlayerFromWorld",
				PlayerList.class, Component.class, boolean.class);
		Redirect redirect = handler.getAnnotation(Redirect.class);

		assertNotNull(redirect);
		assertArrayEquals(new String[]{"removePlayerFromWorld()V"}, redirect.method());
		At injectionPoint = redirect.at();
		assertEquals("INVOKE", injectionPoint.value());
		assertEquals("Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
				+ "Lnet/minecraft/network/chat/Component;Z)V", injectionPoint.target());
	}

	@Test
	@Tag("TestID=VCS-UT-LIF-010")
	void injectsWhitelistDenialAfterVanillaLoginCheck() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.PlayerListMixin", false,
				getClass().getClassLoader());
		var handler = mixin.getDeclaredMethod("baseline$checkWhitelist",
				SocketAddress.class, GameProfile.class, CallbackInfoReturnable.class);
		Inject injection = handler.getAnnotation(Inject.class);

		assertNotNull(injection);
		assertArrayEquals(new String[]{"canPlayerLogin"}, injection.method());
		assertEquals("RETURN", injection.at()[0].value());
		assertTrue(injection.cancellable());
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