package eu.hexasis.baseline.neoforge;

import com.mojang.authlib.GameProfile;
import eu.hexasis.baseline.shared.chat.MessageUtils;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.PlayerAdvancements;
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
	void preservesStyledPlayerIdentityInJoinMessages() {
		Component playerName = styledPlayerName();
		Component formatted = MessageUtils.formatJoin(playerName, JOIN_EVENT_COLOR);

		assertLifecycleMessage(formatted, "multiplayer.player.joined", playerName, JOIN_EVENT_COLOR);
	}

	@Test
	@Tag("TestID=VCS-UT-MSG-002")
	void preservesStyledPlayerIdentityInLeaveMessages() {
		Component playerName = styledPlayerName();
		Component formatted = MessageUtils.formatLeave(playerName, LEAVE_EVENT_COLOR);

		assertLifecycleMessage(formatted, "multiplayer.player.left", playerName, LEAVE_EVENT_COLOR);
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
	@Tag("TestID=VCS-UT-MSG-004")
	void redirectsVanillaDeathBroadcastThroughItsServerPlayerCallSite() throws ReflectiveOperationException {
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.ServerPlayerMixin", false, getClass().getClassLoader());
		var handler = mixin.getDeclaredMethod("baseline$formatVanillaDeathMessage",
				PlayerList.class, Component.class, boolean.class);
		Redirect redirect = handler.getAnnotation(Redirect.class);

		assertNotNull(redirect);
		assertArrayEquals(new String[]{"die"}, redirect.method());
		assertEquals("INVOKE", redirect.at().value());
		assertEquals("Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
				+ "Lnet/minecraft/network/chat/Component;Z)V", redirect.at().target());
	}

	@Test
	@Tag("TestID=VCS-UT-MSG-006")
	void prependsConfiguredPipeAndGreyStyleToVanillaEventMessage() {
		Component original = Component.literal("Alex died").withColor(0x00FF00);

		Component formatted = MessageUtils.prependPipeToVanillaEvent(original, LEAVE_EVENT_COLOR);

		assertEquals(Component.literal("| ").getContents(), formatted.getContents());
		assertEquals(LEAVE_EVENT_COLOR, formatted.getStyle().getColor().getValue());
		assertEquals(0xAAAAAA, formatted.getSiblings().getFirst().getStyle().getColor().getValue());
		assertEquals(0x00FF00, original.getStyle().getColor().getValue());
	}

	@Test
	@Tag("TestID=VCS-UT-MSG-005")
	void redirectsVanillaAdvancementBroadcastFromAwardDisplayLambda() throws ReflectiveOperationException {
		assertNotNull(PlayerAdvancements.class.getDeclaredMethod(
				"lambda$award$2", AdvancementHolder.class, DisplayInfo.class));
		Class<?> mixin = Class.forName(
				"eu.hexasis.baseline.neoforge.mixin.PlayerAdvancementsMixin", false,
				getClass().getClassLoader());
		var handler = mixin.getDeclaredMethod("baseline$formatVanillaAdvancementMessage",
				PlayerList.class, Component.class, boolean.class);
		Redirect redirect = handler.getAnnotation(Redirect.class);

		assertNotNull(redirect);
		assertArrayEquals(new String[]{"lambda$award$2"}, redirect.method());
		assertEquals("INVOKE", redirect.at().value());
		assertEquals("Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage("
				+ "Lnet/minecraft/network/chat/Component;Z)V", redirect.at().target());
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
			Component message, String translationKey, Component playerName, int prefixColor) {
		assertEquals(Component.literal("| ").getContents(), message.getContents());
		assertEquals(prefixColor, message.getStyle().getColor().getValue());
		Component lifecycleText = message.getSiblings().getFirst();
		TranslatableContents contents = assertInstanceOf(TranslatableContents.class, lifecycleText.getContents());
		assertEquals(translationKey, contents.getKey());
		assertEquals(0xAAAAAA, lifecycleText.getStyle().getColor().getValue());
		Component name = (Component) contents.getArgs()[0];
		assertEquals(playerName, name);
	}

	private static Component styledPlayerName() {
		return Component.literal("Alex").withColor(ROLE_COLOR)
				.withStyle(style -> style.withBold(true));
	}
}