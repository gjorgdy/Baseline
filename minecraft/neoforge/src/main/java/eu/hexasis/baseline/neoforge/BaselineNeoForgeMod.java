package eu.hexasis.baseline.neoforge;

import com.mojang.logging.LogUtils;
import eu.hexasis.baseline.client.BaselineClientConfig;
import eu.hexasis.baseline.client.BaselineConnection;
import eu.hexasis.baseline.client.BaselineEventDisplayPolicy;
import eu.hexasis.baseline.client.BaselineImageUploadReceiver;
import eu.hexasis.baseline.client.BaselineLogger;
import eu.hexasis.baseline.client.BaselineMessageHistory;
import eu.hexasis.baseline.client.ChatMarkdownParser;
import eu.hexasis.baseline.client.NicknameRegistry;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.core.registries.BuiltInRegistries;
import org.slf4j.Logger;

import java.util.Optional;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Mod(BaselineNeoForgeMod.MOD_ID)
public final class BaselineNeoForgeMod {
	static final String MOD_ID = "baseline";
	private static final Logger LOGGER = LogUtils.getLogger();
	private final BaselineMessageHistory messageHistory = new BaselineMessageHistory();
	private static final Set<UUID> OFFLINE_WARNED_PLAYERS = ConcurrentHashMap.newKeySet();
	private BaselineConnection connection;
	private BaselineImageUploadReceiver imageUploadReceiver;
	private BaselineClientConfig config;
	private boolean startupEventPending;
	private long lastStatusTick = -200;
	private long serverStartedAtNanos;

	public BaselineNeoForgeMod(IEventBus modEventBus) {
		modEventBus.addListener(this::registerPayloadHandlers);
		NeoForge.EVENT_BUS.addListener(this::onServerStarted);
		NeoForge.EVENT_BUS.addListener(this::onServerStopping);
		NeoForge.EVENT_BUS.addListener(this::onServerTick);
		NeoForge.EVENT_BUS.addListener(this::onServerChat);
		NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);
		NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedOut);
		NeoForge.EVENT_BUS.addListener(this::onLivingDeath);
		NeoForge.EVENT_BUS.addListener(this::onAdvancementEarned);
	}

	private void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
		event.registrar("1").playToServer(ImageUploadChunkPayload.TYPE, ImageUploadChunkPayload.STREAM_CODEC,
				(payload, context) -> context.enqueueWork(() -> {
					if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
						receiveImageUploadChunk(player, payload.chunk());
					}
				}));
	}

	private void onServerStarted(ServerStartedEvent event) {
		messageHistory.clear();
		config = createConfig();
		connection = createConnection(event.getServer(), config);
		imageUploadReceiver = new BaselineImageUploadReceiver(connection);
		startupEventPending = true;
		lastStatusTick = -200;
		serverStartedAtNanos = System.nanoTime();
		connection.start();
	}

	private void onServerTick(ServerTickEvent.Post event) {
		if (startupEventPending && connection != null
				&& connection.sendEvent(0x55AA55, "server_started", null, null, null)
						== BaselineConnection.SendResult.ACCEPTED) {
			startupEventPending = false;
		}
		if (connection != null && event.getServer().getTickCount() - lastStatusTick >= 200) {
			lastStatusTick = event.getServer().getTickCount();
			publishServerStatus(event.getServer());
		}
	}

	private void onServerStopping(ServerStoppingEvent event) {
		if (imageUploadReceiver != null) {
			imageUploadReceiver.close();
			imageUploadReceiver = null;
		}
		if (connection != null) {
			if (connection.sendEvent(0xFF5555, "server_closed", null, null, null)
					== BaselineConnection.SendResult.ACCEPTED) {
				connection.stopAfterQueuedEvents();
			} else {
				connection.stop();
			}
			connection = null;
		}
		startupEventPending = false;
	}

	private void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (connection != null && event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			BookNicknameUpdater.refreshInventory(player);
			connection.requestNickname(player.getUUID());
			publishServerStatus(player.level().getServer());
		}
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			replayRecentMessages(player, config);
			publishJoinEvent(player);
		}
	}

	private void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			if (imageUploadReceiver != null) {
				imageUploadReceiver.removePlayer(player.getUUID());
			}
			publishServerStatus(player.level().getServer());
			publishPlayerEvent("Player left", player.getGameProfile().getName() + " left the game",
					config == null ? null : config.leaveEventColorHex(),
					player.getGameProfile().getName() + " left the game", player.getUUID(), null);
		}
	}

	private void receiveImageUploadChunk(
			net.minecraft.server.level.ServerPlayer player, BaselineImageUploadChunk chunk) {
		BaselineImageUploadReceiver receiver = imageUploadReceiver;
		if (receiver == null) {
			player.sendSystemMessage(sendImageWarning("Baseline is not ready."));
			return;
		}
		MinecraftServer server = player.level().getServer();
		receiver.receive(player.getUUID(), player.getGameProfile().getName(), chunk,
				reason -> server.execute(() -> player.sendSystemMessage(sendImageWarning(reason))));
	}

	private void onLivingDeath(LivingDeathEvent event) {
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			Component deathMessage = player.getCombatTracker().getDeathMessage();
			Component displayName = player.getDisplayName();
			var nameColor = displayName.getStyle().getColor();
			publishPlayerEvent("Player died", deathMessage,
					config == null ? null : config.deathEventColorHex(),
					displayName.getString(), player.getUUID(), null,
					nameColor == null ? null : nameColor.getValue());
		}
	}

	private void onAdvancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			var display = event.getAdvancement().value().display().orElse(null);
			if (display != null) {
				String advancementTitle = display.getTitle().getString();
				String content = "## " + advancementTitle + "\n" + display.getDescription().getString();
				publishPlayerEvent("Advancement earned", content,
						config == null ? null : config.advancementEventColorHex(),
						player.getGameProfile().getName() + " has made the advancement",
						player.getUUID(), advancementIconUrl(display.getIcon().getItem()));
			}
		}
	}

	private void onServerChat(ServerChatEvent event) {
		event.setCanceled(true);
		if (connection == null) {
			BaselineClientConfig currentConfig = config == null ? createConfig() : config;
			if (!BaselineConnection.normalizeMessage(event.getRawText()).isBlank()) {
				displayMessage(event.getPlayer().level().getServer(), currentConfig,
						BaselineConnection.offlineChatMessage(currentConfig, event.getPlayer().getUUID(),
								event.getPlayer().getGameProfile().getName(), event.getRawText()));
			}
			return;
		}
		BaselineConnection.SendResult result =
				connection.sendChat(event.getPlayer().getUUID(),
						event.getPlayer().getGameProfile().getName(), event.getRawText());
		if (result == BaselineConnection.SendResult.QUEUE_FULL) {
			event.getPlayer().sendSystemMessage(sendWarning("Baseline is busy."));
		}
	}

	private static BaselineClientConfig createConfig() {
		try {
			return BaselineClientConfig.loadOrCreate(
					FMLPaths.CONFIGDIR.get().resolve("baseline.json"),
					"neoforge-server", "NeoForge Server", "N",
					BaselineProtocol.serverColorHex("neoforge-server"));
		} catch (IOException e) {
			throw new IllegalStateException("Could not load Baseline config.", e);
		}
	}

	private static Component sendWarning(String reason) {
		return Component.literal("Your message could not be sent to other servers: " + reason)
				.withStyle(ChatFormatting.RED);
	}

	private static Component sendImageWarning(String reason) {
		return Component.literal("Your image could not be shared: " + reason).withStyle(ChatFormatting.RED);
	}

	private BaselineConnection createConnection(MinecraftServer server, BaselineClientConfig config) {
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
				message -> server.execute(() -> {
					messageHistory.add(message);
					displayMessage(server, config, message);
				}),
				playerId -> server.execute(() -> {
					refreshPlayerList(server, playerId);
					server.getPlayerList().getPlayers().forEach(
							viewer -> BookNicknameUpdater.refreshBooksForAuthor(viewer, playerId));
				}),
				event -> server.execute(() -> {
					if (BaselineEventDisplayPolicy.isLocallyPublishedJoin(event, config.serverId())) {
						return;
					}
					messageHistory.add(event);
					if (BaselineEventDisplayPolicy.shouldDisplayLive(event, config.serverId())) {
						displayEvent(server, config, event);
					}
				}));
	}

	private void publishServerStatus(MinecraftServer server) {
		BaselineConnection currentConnection = connection;
		if (currentConnection == null) {
			return;
		}
		var players = server.getPlayerList().getPlayers().stream()
				.map(player -> new BaselineServerStatus.Player(player.getUUID(), player.getGameProfile().getName()))
				.toList();
		BaselineConnection.SendResult result = currentConnection.sendStatus(
				(System.nanoTime() - serverStartedAtNanos) / 1_000_000_000L,
				server.getPlayerList().getMaxPlayers(), players);
		if (result == BaselineConnection.SendResult.QUEUE_FULL) {
			LOGGER.warn("Could not send Baseline server status because the outbound queue is full.");
		}
	}

	private static String advancementIconUrl(net.minecraft.world.item.Item item) {
		var itemId = BuiltInRegistries.ITEM.getKey(item);
		if (!"minecraft".equals(itemId.getNamespace())) {
			return null;
		}
		return "https://assets.mcasset.cloud/26.3/assets/minecraft/textures/item/"
				+ itemId.getPath() + ".png";
	}

	private void publishPlayerEvent(
			String title, String content, String colorHex, String author, UUID playerId, String image) {
		publishPlayerEvent(title, content, colorHex, author, playerId, image, null);
	}

	private void publishPlayerEvent(
			String title, Component content, String colorHex, String author, UUID playerId, String image,
			Integer authorColor) {
		publishPlayerEvent(title, content.getString(), colorHex, author, playerId, image, authorColor);
	}

	private void publishPlayerEvent(
			String title, String content, String colorHex, String author, UUID playerId, String image,
			Integer authorColor) {
		if (connection == null || colorHex == null) {
			return;
		}
		int color = Integer.parseInt(colorHex.substring(1), 16);
		String icon = "https://render.crafty.gg/3d/head/" + playerId;
		BaselineConnection.SendResult result =
				connection.sendEvent(color, title, icon, image, content, author, authorColor);
		if (result == BaselineConnection.SendResult.QUEUE_FULL) {
			LOGGER.warn("Could not send Baseline event because the outbound queue is full: {}", title);
		}
	}

	private void publishJoinEvent(net.minecraft.server.level.ServerPlayer player) {
		String playerName = player.getGameProfile().getName();
		String content = playerName + " joined the game";
		BaselineClientConfig currentConfig = config;
		if (currentConfig == null) {
			player.sendSystemMessage(Component.literal(content).withStyle(ChatFormatting.YELLOW));
			return;
		}

		String colorHex = currentConfig.joinEventColorHex();
		int color = colorHex == null ? 0xFFFF55 : Integer.parseInt(colorHex.substring(1), 16);
		BaselineConnection currentConnection = connection;
		String channel = currentConnection == null
				? BaselineProtocol.channelForServer(currentConfig.serverId())
				: currentConnection.channelForServer(currentConfig.serverId());
		String icon = "https://render.crafty.gg/3d/head/" + player.getUUID();
		BaselineEvent event = new BaselineEvent(currentConfig.serverId(), currentConfig.serverName(), channel,
				color, "Player joined", icon, null, content, content);
		messageHistory.add(event);
		player.sendSystemMessage(formatEvent(currentConfig, event));
		if (currentConnection != null && colorHex != null) {
			BaselineConnection.SendResult result = currentConnection.sendEvent(
					color, "Player joined", icon, null, content, content);
			if (result == BaselineConnection.SendResult.ACCEPTED) {
				return;
			}
			if (result == BaselineConnection.SendResult.QUEUE_FULL) {
				LOGGER.warn("Could not send Baseline event because the outbound queue is full: Player joined");
			}
		}
	}

	private static void refreshPlayerList(MinecraftServer server, UUID playerId) {
		var player = server.getPlayerList().getPlayer(playerId);
		if (player == null) {
			return;
		}
		server.getPlayerList().broadcastAll(new ClientboundPlayerInfoRemovePacket(java.util.List.of(playerId)));
		server.getPlayerList().broadcastAll(
				ClientboundPlayerInfoUpdatePacket.createPlayerInitializing(java.util.List.of(player)));
	}

	private void displayMessage(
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

	private void replayRecentMessages(
			net.minecraft.server.level.ServerPlayer player, BaselineClientConfig config) {
		if (config == null) {
			return;
		}
		for (BaselineProtocol.Frame frame : messageHistory.snapshot()) {
			switch (frame.type()) {
				case "CHAT" -> player.sendSystemMessage(formatMessage(config, BaselineProtocol.decodeChat(frame)));
				case "EVENT" -> player.sendSystemMessage(formatEvent(config, BaselineProtocol.decodeEvent(frame)));
				default -> LOGGER.warn("Ignoring unexpected frame in Baseline message history: {}", frame.type());
			}
		}
	}

	private Component formatMessage(BaselineClientConfig config, BaselineChatMessage message) {
		String displayName = message.user().displayName();
		UUID playerId = message.user().minecraftUuid();
		int roleColor = playerId == null ? 0xFFFFFF : NicknameRegistry.roleColorValueFor(playerId);
		var player = Component.literal(displayName)
				.withStyle(style -> style.withColor(roleColor));
		player = player.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
				playerHoverText(message))));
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
						.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
								Component.literal(message.channel()))));
		return Component.literal("[").append(label).append(Component.literal("] <"))
				.append(player).append(Component.literal("> "))
				.append(formatChatText(message.message()));
	}

	private Component playerHoverText(BaselineChatMessage message) {
		String originalUsername = message.sourceUsername() == null
				? "Unknown" : message.sourceUsername();
		String origin = message.sourcePlatform().equals("Minecraft")
				? "Minecraft · " + message.sourceServerName() : message.sourcePlatform();
		return Component.literal("Nickname: " + message.user().displayName()
				+ "\nSent from: " + origin
				+ "\n" + message.sourcePlatform() + " username: " + originalUsername);
	}

	private MutableComponent formatChatText(String text) {
		MutableComponent formatted = Component.empty();
		for (ChatMarkdownParser.Segment segment : ChatMarkdownParser.parse(text)) {
			Component component = Component.literal(segment.text()).withStyle(style -> {
				var updated = style.withColor(segment.color() == null ? 0xCCCCCC : segment.color())
						.withBold(segment.bold())
						.withItalic(segment.italic())
						.withUnderlined(segment.underlined())
						.withStrikethrough(segment.strikethrough())
						.withObfuscated(segment.spoiler());
				if (segment.link() != null) {
					updated = updated.withClickEvent(new net.minecraft.network.chat.ClickEvent(
							net.minecraft.network.chat.ClickEvent.Action.OPEN_URL, segment.link()));
				}
				if (segment.spoiler()) {
					updated = updated.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
							Component.literal(segment.text())));
				} else if (segment.link() != null) {
					updated = updated.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
							Component.literal(segment.link())));
				}
				return updated;
			});
			formatted = formatted.append(component);
		}
		return formatted;
	}

	private void displayEvent(MinecraftServer server, BaselineClientConfig config, BaselineEvent event) {
		server.getPlayerList().broadcastSystemMessage(formatEvent(config, event), false);
	}

	private Component formatEvent(BaselineClientConfig config, BaselineEvent event) {
		if (event.title().equals("server_started")) {
			return Component.literal("Server started").withStyle(ChatFormatting.AQUA);
		}
		if (event.title().equals("Player joined") && event.content() != null) {
			return Component.literal(event.content()).withStyle(ChatFormatting.YELLOW);
		}
		if (event.title().equals("Player left") && event.content() != null) {
			return Component.literal(event.content()).withStyle(ChatFormatting.YELLOW);
		}
		if (event.title().equals("Player died") && event.content() != null && !event.content().isBlank()) {
			return formatDeathMessage(event);
		}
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
		boolean deathEvent = event.title().equals("Player died");
		var message = deathEvent && event.content() != null && !event.content().isBlank()
				? label.append(Component.literal(event.content()).withStyle(style -> style.withColor(event.color())))
				: label.append(title);
		if (event.author() != null
				&& !event.title().equals("Player joined")
				&& !event.title().equals("Player left")
				&& !deathEvent) {
			String localContent = event.content() == null ? "" : event.content().replaceFirst("^## ", "");
			message = label.append(Component.literal(event.author() + ": " + localContent));
		}
		if (!deathEvent && event.author() == null
				&& event.content() != null && !event.content().isBlank()) {
			message = message.append(Component.literal(": " + event.content()));
		}
		return message;
	}

	private Component formatDeathMessage(BaselineEvent event) {
		String content = event.content();
		String playerName = event.author();
		int nameStart = playerName == null ? -1 : content.indexOf(playerName);
		if (nameStart < 0) {
			return Component.literal(content).withStyle(ChatFormatting.GRAY);
		}

		return Component.literal(content.substring(0, nameStart)).withStyle(ChatFormatting.GRAY)
				.append(Component.literal(playerName).withStyle(style ->
						style.withColor(event.authorColor() == null ? 0xFFFFFF : event.authorColor())))
				.append(Component.literal(content.substring(nameStart + playerName.length()))
						.withStyle(ChatFormatting.GRAY));
	}
}
