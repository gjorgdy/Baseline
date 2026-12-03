package eu.hexasis.baseline.fabric;

import com.mojang.logging.LogUtils;
import eu.hexasis.baseline.client.BaselineClientConfig;
import eu.hexasis.baseline.client.BaselineConnection;
import eu.hexasis.baseline.client.BaselineLogger;
import eu.hexasis.baseline.client.NicknameRegistry;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.ChatFormatting;
import org.slf4j.Logger;

import java.util.Set;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class BaselineFabricMod implements DedicatedServerModInitializer {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Set<UUID> OFFLINE_WARNED_PLAYERS = ConcurrentHashMap.newKeySet();
	private static BaselineConnection connection;
	private static BaselineClientConfig config;

	@Override
	public void onInitializeServer() {
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			BookNicknameUpdater.refreshInventory(handler.player);
			if (connection != null) {
				connection.requestNickname(handler.player.getUUID());
			}
			ServerPlayer player = handler.player;
			publishPlayerEvent("Player joined", player.getGameProfile().name() + " joined the game",
					config == null ? null : config.joinEventColorHex(),
					player.getGameProfile().name() + " joined the game", player.getUUID(), null);
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
				publishPlayerEvent("Player left",
						handler.player.getGameProfile().name() + " left the game",
						config == null ? null : config.leaveEventColorHex(),
						handler.player.getGameProfile().name() + " left the game",
						handler.player.getUUID(), null));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer player) {
				String deathMessage = player.getCombatTracker().getDeathMessage().getString();
				publishPlayerEvent("Player died", deathMessage,
						config == null ? null : config.deathEventColorHex(),
						deathMessage, player.getUUID(), null);
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			config = createConfig();
			connection = createConnection(server, config);
			connection.start();
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			if (connection != null) {
				connection.stop();
				connection = null;
			}
		});
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, parameters) -> {
			if (connection == null) {
				BaselineClientConfig currentConfig = config == null ? createConfig() : config;
				if (!BaselineConnection.normalizeMessage(message.signedContent()).isBlank()) {
					displayOfflineMessage(sender.level().getServer(), currentConfig,
							BaselineConnection.offlineChatMessage(currentConfig, sender.getUUID(),
									sender.getGameProfile().name(), message.signedContent()));
				}
				return false;
			}
			BaselineConnection.SendResult result =
					connection.sendChat(sender.getUUID(), sender.getGameProfile().name(), message.signedContent());
			if (result == BaselineConnection.SendResult.QUEUE_FULL) {
				sender.sendSystemMessage(sendWarning("Baseline is busy."));
			}
			return false;
		});
	}

	private static BaselineClientConfig createConfig() {
		try {
			return BaselineClientConfig.loadOrCreate(
					FabricLoader.getInstance().getConfigDir().resolve("baseline.json"),
					"fabric-server", "Fabric Server", "F", BaselineProtocol.serverColorHex("fabric-server"));
		} catch (IOException e) {
			throw new IllegalStateException("Could not load Baseline config.", e);
		}
	}

	private static Component sendWarning(String reason) {
		return Component.literal("Your message could not be sent to other servers: " + reason)
				.withStyle(ChatFormatting.RED);
	}

	private static BaselineConnection createConnection(MinecraftServer server, BaselineClientConfig config) {
		BaselineLogger logger = new BaselineLogger() {
			@Override
			public void info(String message) {
				LOGGER.info("{}", message);
			}

			@Override
			public void warn(String message) {
				LOGGER.warn("{}", message);
			}

			@Override
			public void warn(String message, Throwable error) {
				LOGGER.warn(message, error);
			}
		};
		return new BaselineConnection(config, logger,
				message -> server.execute(() -> displayMessage(server, config, message)),
				playerId -> server.execute(() -> {
					refreshPlayerList(server, playerId);
					server.getPlayerList().getPlayers().forEach(
							viewer -> BookNicknameUpdater.refreshBooksForAuthor(viewer, playerId));
				}),
				event -> server.execute(() -> displayEvent(server, config, event)));
	}

	public static void onAdvancementGranted(ServerPlayer player, AdvancementHolder advancement) {
		var display = advancement.value().display().orElse(null);
		if (display != null) {
			BaselineClientConfig currentConfig = config;
			String advancementTitle = display.title().getString();
			String content = "## " + advancementTitle + "\n" + display.description().getString();
			publishPlayerEvent("Advancement earned", content,
					currentConfig == null ? null : currentConfig.advancementEventColorHex(),
					player.getGameProfile().name() + " has made the advancement",
					player.getUUID(), advancementIconUrl(display.icon().item().value()));
		}
	}

	private static String advancementIconUrl(net.minecraft.world.item.Item item) {
		Identifier itemId = BuiltInRegistries.ITEM.getKey(item);
		if (!"minecraft".equals(itemId.getNamespace())) {
			return null;
		}
		return "https://assets.mcasset.cloud/26.3/assets/minecraft/textures/item/"
				+ itemId.getPath() + ".png";
	}

	private static void publishPlayerEvent(
			String title, String content, String colorHex, String author, UUID playerId, String image) {
		BaselineConnection currentConnection = connection;
		if (currentConnection == null || colorHex == null) {
			return;
		}
		int color = Integer.parseInt(colorHex.substring(1), 16);
		String icon = "https://mc-heads.net/avatar/" + playerId + "/64";
		BaselineConnection.SendResult result =
				currentConnection.sendEvent(color, title, icon, image, content, author);
		if (result == BaselineConnection.SendResult.QUEUE_FULL) {
			LOGGER.warn("Could not send Baseline event because the outbound queue is full: {}", title);
		}
	}

	private static void refreshPlayerList(MinecraftServer server, UUID playerId) {
		ServerPlayer player = server.getPlayerList().getPlayer(playerId);
		if (player == null) {
			return;
		}
		server.getPlayerList().broadcastAll(new ClientboundPlayerInfoRemovePacket(java.util.List.of(playerId)));
		server.getPlayerList().broadcastAll(
				ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(java.util.List.of(player)));
	}

	private static void displayMessage(
			MinecraftServer server, BaselineClientConfig config, BaselineChatMessage message) {
		UUID playerId = message.user().minecraftUuid();
		if (BaselineProtocol.isOfflineChannel(message.channel())
				&& playerId != null && OFFLINE_WARNED_PLAYERS.add(playerId)) {
			var player = server.getPlayerList().getPlayer(playerId);
			if (player != null) {
				player.sendSystemMessage(sendWarning("Baseline is not connected."));
			}
		}
		server.getPlayerList().broadcastSystemMessage(formatMessage(config, message), false);
	}

	private static void displayOfflineMessage(
			MinecraftServer server, BaselineClientConfig config, BaselineChatMessage message) {
		displayMessage(server, config, message);
	}

	private static Component formatMessage(BaselineClientConfig config, BaselineChatMessage message) {
		String displayName = message.user().displayName();
		UUID playerId = message.user().minecraftUuid();
		int roleColor = playerId == null ? 0xFFFFFF : NicknameRegistry.roleColorValueFor(playerId);
		var player = Component.literal(displayName)
				.withStyle(style -> style.withColor(roleColor));
		if (playerId != null) {
			player = player.withStyle(style -> style.withHoverEvent(new HoverEvent.ShowEntity(
					new HoverEvent.EntityTooltipInfo(
							BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("player")),
							playerId, Component.literal(displayName)))));
		}
		boolean offline = BaselineProtocol.isOfflineChannel(message.channel());
		String ownChannelName = connection == null
				? BaselineProtocol.channelForServer(config.serverId())
				: connection.channelForServer(config.serverId());
		boolean ownChannel = message.channel().equals(ownChannelName);
		String labelText = offline ? "/" : ownChannel ? config.channelLabel()
				: BaselineProtocol.channelLabel(message.channel());
		String colorHex = offline ? BaselineProtocol.OFFLINE_COLOR_HEX : ownChannel ? config.channelColorHex()
				: BaselineProtocol.channelColorHex(message.channel(),
						connection == null ? "baseline" : connection.channelPrefix(),
						connection == null ? "global" : connection.globalChannelName());
		int color = Integer.parseInt(colorHex.substring(1), 16);
		Component label = Component.literal(labelText)
				.withStyle(style -> style.withColor(color)
						.withHoverEvent(new HoverEvent.ShowText(Component.literal(message.channel()))));
		return Component.literal("[").append(label).append(Component.literal("] <"))
				.append(player).append(Component.literal("> "))
				.append(Component.literal(message.message())
						.withStyle(style -> style.withColor(0xCCCCCC)));
	}

	private static void displayEvent(MinecraftServer server, BaselineClientConfig config, BaselineEvent event) {
		String labelText = BaselineProtocol.channelLabel(event.channel());
		String ownChannelName = connection == null
				? BaselineProtocol.channelForServer(config.serverId())
				: connection.channelForServer(config.serverId());
		String channelColorHex = event.channel().equals(ownChannelName)
				? config.channelColorHex() : BaselineProtocol.channelColorHex(event.channel(),
						connection == null ? "baseline" : connection.channelPrefix(),
						connection == null ? "global" : connection.globalChannelName());
		int channelColor = Integer.parseInt(channelColorHex.substring(1), 16);
		var label = Component.literal("[" + labelText + "] ")
				.withStyle(style -> style.withColor(channelColor));
		var title = Component.literal(event.title())
				.withStyle(style -> style.withColor(event.color()));
		var message = label.append(title);
		if (event.author() != null
				&& !event.title().equals("Player joined")
				&& !event.title().equals("Player left")
				&& !event.title().equals("Player died")) {
			String localContent = event.content() == null ? "" : event.content().replaceFirst("^## ", "");
			message = label.append(Component.literal(event.author() + ": " + localContent));
		}
		if (event.author() == null && event.content() != null && !event.content().isBlank()) {
			message = message.append(Component.literal(": " + event.content()));
		}
		server.getPlayerList().broadcastSystemMessage(message, false);
	}
}
