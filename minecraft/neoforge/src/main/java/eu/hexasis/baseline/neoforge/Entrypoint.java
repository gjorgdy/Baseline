package eu.hexasis.baseline.neoforge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import eu.hexasis.baseline.client.chat.AdvancementEventContent;
import eu.hexasis.baseline.client.chat.AdvancementMessageType;
import eu.hexasis.baseline.client.chat.ChannelPolicy;
import eu.hexasis.baseline.client.chat.ChatTooltipText;
import eu.hexasis.baseline.client.chat.MarkdownParser;
import eu.hexasis.baseline.client.chat.PrivateMessageNameColor;
import eu.hexasis.baseline.client.config.LanguageConfig;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.client.connection.MentionSuggestionsReceiver;
import eu.hexasis.baseline.client.chat.DiscordGuildEmojiRegistry;
import eu.hexasis.baseline.client.image.UploadReceiver;
import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.shared.chat.MessageUtils;
import eu.hexasis.baseline.shared.config.MinecraftGameServerConfigDefaults;
import eu.hexasis.baseline.shared.runtime.MinecraftServerRuntime;
import eu.hexasis.baseline.shared.runtime.MinecraftServerRuntimeHost;
import eu.hexasis.baseline.server.config.GameServerConfig;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUploadChunk;
import eu.hexasis.baseline.protocol.BaselineMentionSuggestion;
import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselinePrivateMessage;
import eu.hexasis.baseline.protocol.BaselinePrivateMessageResult;
import eu.hexasis.baseline.protocol.BaselineServerStatus;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.TextColor;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.core.registries.BuiltInRegistries;
import org.slf4j.Logger;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Mod(Entrypoint.MOD_ID)
public final class Entrypoint implements MinecraftServerRuntimeHost<MinecraftServer> {
	static final String MOD_ID = "baseline";
	private static final Logger LOGGER = LogUtils.getLogger();
	private static volatile MinecraftServerRuntime<MinecraftServer> activeRuntime;
	private final MinecraftServerRuntime<MinecraftServer> runtime = new MinecraftServerRuntime<>();

	public Entrypoint(IEventBus modEventBus) {
		activeRuntime = runtime;
		modEventBus.addListener(this::registerPayloadHandlers);
		NeoForge.EVENT_BUS.addListener(this::onServerStarting);
		NeoForge.EVENT_BUS.addListener(this::onServerStarted);
		NeoForge.EVENT_BUS.addListener(this::onServerStopping);
		NeoForge.EVENT_BUS.addListener(this::onServerTick);
		NeoForge.EVENT_BUS.addListener(this::onRegisterCommands);
		NeoForge.EVENT_BUS.addListener(this::onServerChat);
		NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedIn);
		NeoForge.EVENT_BUS.addListener(this::onPlayerLoggedOut);
		NeoForge.EVENT_BUS.addListener(this::onLivingDeath);
		NeoForge.EVENT_BUS.addListener(this::onAdvancementEarned);
	}

	private void registerPayloadHandlers(RegisterPayloadHandlersEvent event) {
		var registrar = event.registrar("1");
		registrar.playToServer(MentionQueryPayload.TYPE, MentionQueryPayload.STREAM_CODEC,
				(payload, context) -> context.enqueueWork(() -> {
					if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
						runtime.requestMentionSuggestions(player.level().getServer(), player.getUUID(),
								payload.requestId(), payload.prefix());
					}
				}));
		registrar.playToClient(MentionSuggestionsPayload.TYPE, MentionSuggestionsPayload.STREAM_CODEC,
				(payload, context) -> context.enqueueWork(
						() -> MentionSuggestionsReceiver.receive(payload.result())));
		event.registrar("1").optional().playToClient(
				DiscordEmojiSnapshotPayload.TYPE, DiscordEmojiSnapshotPayload.STREAM_CODEC,
				(payload, context) -> context.enqueueWork(
						() -> DiscordGuildEmojiRegistry.replaceSnapshot(payload.emojis())));
		registrar.playToServer(ImageUploadChunkPayload.TYPE, ImageUploadChunkPayload.STREAM_CODEC,
				(payload, context) -> context.enqueueWork(() -> {
					if (context.player() instanceof net.minecraft.server.level.ServerPlayer player) {
						receiveImageUploadChunk(player, payload.chunk(), payload.globalChannel());
					}
				}));
	}

	private void onServerStarted(ServerStartedEvent event) {
		runtime.onServerStarted(event.getServer(), this);
	}

	private void onServerStarting(ServerStartingEvent event) {
		runtime.onServerStarting(event.getServer(), this);
	}

	private void onServerTick(ServerTickEvent.Post event) {
		runtime.onServerTick(event.getServer(), this, event.getServer().getTickCount());
	}

	private void onServerStopping(ServerStoppingEvent event) {
		runtime.onServerStopping(event.getServer(), this);
	}

	private void onRegisterCommands(RegisterCommandsEvent event) {
		registerPrivateMessageCommands(event.getDispatcher());
	}

	private void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
		if (runtime.connection() != null
				&& event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			BookNicknameUpdater.refreshInventory(player);
			refreshPlayerList(player.level().getServer(), player.getUUID());
			runtime.publishServerStatus(player.level().getServer());
		}
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			if (!isBaselineEnabled(player.level().getServer())) {
				return;
			}
			deliverDiscordEmojiSnapshot(player, runtime.discordEmojis());
			replayRecentMessages(player, runtime.config());
			publishJoinEvent(player);
		}
	}

	private void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			if (runtime.imageUploadReceiver() != null) {
				runtime.imageUploadReceiver().removePlayer(player.getUUID());
			}
			runtime.publishServerStatus(player.level().getServer());
			String playerName = Registry.displayNameFor(player.getUUID(), player.getGameProfile().getName());
			publishPlayerEvent("Player left", playerName + " left the game",
					runtime.config() == null ? null : runtime.config().leaveEventColorHex(),
					playerName, player.getUUID(), null, Registry.roleColorValueFor(player.getUUID()));
		}
	}

	private void receiveImageUploadChunk(
			net.minecraft.server.level.ServerPlayer player, BaselineImageUploadChunk chunk, boolean globalChannel) {
		UploadReceiver receiver = runtime.imageUploadReceiver();
		if (receiver == null) {
			player.sendSystemMessage(sendImageWarning(
					runtime.config(), language(runtime.config()).baselineNotReady()));
			return;
		}
		MinecraftServer server = player.level().getServer();
		receiver.receive(player.getUUID(), player.getGameProfile().getName(), chunk, globalChannel,
				reason -> server.execute(() -> player.sendSystemMessage(sendImageWarning(runtime.config(), reason))));
	}

	private void onLivingDeath(LivingDeathEvent event) {
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			Component deathMessage = player.getCombatTracker().getDeathMessage();
			Component displayName = player.getDisplayName();
			var nameColor = displayName.getStyle().getColor();
			publishPlayerEvent("Player died", deathMessage,
					runtime.config() == null ? null : runtime.config().deathEventColorHex(),
					displayName.getString(), player.getUUID(), null,
					nameColor == null ? null : nameColor.getValue());
		}
	}

	private void onAdvancementEarned(AdvancementEvent.AdvancementEarnEvent event) {
		if (event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
			var display = event.getAdvancement().value().display().orElse(null);
			if (display != null && display.shouldAnnounceChat()) {
				AdvancementMessageType messageType = AdvancementMessageType.fromFrameName(display.getType().name());
				Component displayName = player.getDisplayName();
				var nameColor = displayName.getStyle().getColor();
				String advancementTitle = display.getTitle().getString();
				String content = "## " + advancementTitle + "\n" + display.getDescription().getString();
				publishPlayerEvent(messageType.eventTitle(), content,
						runtime.config() == null ? null : runtime.config().advancementEventColorHex(),
						displayName.getString(), player.getUUID(), advancementIconUrl(display.getIcon().getItem()),
						nameColor == null ? null : nameColor.getValue());
			}
		}
	}

	private void onServerChat(ServerChatEvent event) {
		MinecraftServer server = event.getPlayer().level().getServer();
		if (!isBaselineEnabled(server)) {
			if (server.isSingleplayer()) {
				event.setCanceled(true);
				String text = event.getRawText();
				if (!RelayConnection.normalizeMessage(text).isBlank()) {
					event.getPlayer().sendSystemMessage(Component.translatable(
							"chat.type.text", event.getPlayer().getDisplayName(), formatChatText(text, Map.of())));
				}
			}
			return;
		}
		event.setCanceled(true);
		if (runtime.connection() == null) {
			GameServerConfig currentConfig = runtime.config() == null
					? createConfig(event.getPlayer().level().getServer()) : runtime.config();
			if (!RelayConnection.normalizeMessage(event.getRawText()).isBlank()) {
				displayMessage(event.getPlayer().level().getServer(), currentConfig,
						RelayConnection.offlineChatMessage(currentConfig, event.getPlayer().getUUID(),
								event.getPlayer().getGameProfile().getName(), event.getRawText()));
			}
			return;
		}
		RelayConnection.SendResult result =
				runtime.connection().sendChat(event.getPlayer().getUUID(),
						event.getPlayer().getGameProfile().getName(), event.getRawText());
		if (result == RelayConnection.SendResult.QUEUE_FULL) {
			event.getPlayer().sendSystemMessage(
					sendWarning(runtime.config(), language(runtime.config()).baselineBusy()));
		}
	}

	@Override
	public boolean isBaselineEnabled(MinecraftServer server) {
		return ChannelPolicy.isEnabled(server.isSingleplayer(), server.getPort() > 0);
	}

	@Override
	public Cache createWhitelistCache(MinecraftServer server, GameServerConfig config) {
		var configDirectory = FMLPaths.CONFIGDIR.get();
		return new Cache(configDirectory.resolve("baseline").resolve("player_cache.json"));
	}

	@Override
	public GameServerConfig createConfig(MinecraftServer server) {
		var configDirectory = FMLPaths.CONFIGDIR.get();
		var baselineConfigDirectory = configDirectory.resolve("baseline");
		var configFile = baselineConfigDirectory.resolve("config.json5");
		String serverId = "neoforge-server";
		String serverName = "NeoForge Server";
		String channelLabel = "N";
		String channelColor = BaselineProtocol.serverColorHex(serverId);
		try {
			if (server.isSingleplayer()) {
				return GameServerConfig.loadOrDefault(configFile, serverId, serverName,
						channelLabel, channelColor, "minecraft", MinecraftGameServerConfigDefaults.create());
			}
			return GameServerConfig.loadOrCreate(configFile, serverId, serverName,
						channelLabel, channelColor, "minecraft", MinecraftGameServerConfigDefaults.create());
		} catch (IOException e) {
			throw new IllegalStateException("Could not load server config.", e);
		}
	}

	private static LanguageConfig language(GameServerConfig config) {
		return config == null ? LanguageConfig.defaults() : config.language();
	}

	private static Component sendWarning(GameServerConfig config, String reason) {
		return Component.literal(language(config).messageSendFailed(reason))
				.withStyle(ChatFormatting.RED);
	}

	private static Component sendImageWarning(GameServerConfig config, String reason) {
		return Component.literal(language(config).imageShareFailed(reason)).withStyle(ChatFormatting.RED);
	}

	@Override
	public eu.hexasis.baseline.client.logging.Logger createLogger() {
		eu.hexasis.baseline.client.logging.Logger logger =
				new eu.hexasis.baseline.client.logging.Logger() {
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
		return logger;
	}

	@Override
	public void execute(MinecraftServer server, Runnable task) {
		server.execute(task);
	}

	@Override
	public void kickPlayer(MinecraftServer server, UUID playerId, String reason) {
		var player = server.getPlayerList().getPlayer(playerId);
		if (player != null) {
			player.connection.disconnect(Component.literal(reason).withStyle(ChatFormatting.RED));
		}
	}

	@Override
	public void refreshNickname(MinecraftServer server, UUID playerId) {
		refreshPlayerList(server, playerId);
		server.getPlayerList().getPlayers().forEach(
				viewer -> BookNicknameUpdater.refreshBooksForAuthor(viewer, playerId));
	}

	@Override
	public void deliverMentionSuggestions(
			MinecraftServer server, UUID playerId, UUID requestId, List<BaselineMentionSuggestion> suggestions) {
		net.minecraft.server.level.ServerPlayer player = server.getPlayerList().getPlayer(playerId);
		if (player != null) {
			PacketDistributor.sendToPlayer(player, new MentionSuggestionsPayload(requestId, suggestions));
		}
	}

	@Override
	public void deliverDiscordEmojiSnapshot(MinecraftServer server, List<BaselineDiscordEmoji> emojis) {
		server.getPlayerList().getPlayers().forEach(player -> deliverDiscordEmojiSnapshot(player, emojis));
	}

	private static void deliverDiscordEmojiSnapshot(
			net.minecraft.server.level.ServerPlayer player, List<BaselineDiscordEmoji> emojis) {
		DiscordEmojiSnapshotPayload payload = new DiscordEmojiSnapshotPayload(emojis);
		if (player.connection.hasChannel(payload)) {
			PacketDistributor.sendToPlayer(player, payload);
		}
	}

	public static Component whitelistDenial(String playerName, UUID playerId) {
		MinecraftServerRuntime<MinecraftServer> currentRuntime = activeRuntime;
		GameServerConfig config = currentRuntime == null ? null : currentRuntime.config();
		RelayConnection connection = currentRuntime == null ? null : currentRuntime.connection();
		String serverId = connection != null ? connection.serverScope()
				: config == null ? "unknown" : config.serverId();
		LOGGER.info("Checking whitelist for player '{}' ({}) on server '{}'.",
				playerName, playerId, serverId);
		if (config == null) {
			LOGGER.warn("Whitelist verification skipped because server config is unavailable; allowing player '{}'.",
					playerName);
			return null;
		}
		boolean allowed = currentRuntime == null || currentRuntime.isPlayerAllowedToJoin(playerName, playerId);
		if (allowed && !config.whitelistEnabled()) {
			LOGGER.info("Whitelist enforcement is disabled; allowing player '{}'.", playerName);
		}
		if (allowed) {
			return null;
		}
		if (!config.whitelistEnabled()) {
			LOGGER.warn("Could not retrieve player profile for '{}'; denying login.", playerName);
			return Component.literal("Could not retrieve your Baseline player profile. Please try again later.")
					.withStyle(ChatFormatting.RED);
		}
		LOGGER.warn("Player '{}' is not permitted by the current whitelist check; denying login.", playerName);
		return Component.literal(config.language().whitelistLoginDenied())
				.withStyle(ChatFormatting.RED);
	}

	@Override
	public List<BaselineServerStatus.Player> players(MinecraftServer server) {
		return server.getPlayerList().getPlayers().stream()
				.map(player -> new BaselineServerStatus.Player(
						player.getUUID(), player.getGameProfile().getName(), playerIpAddress(player)))
				.toList();
	}

	private static String playerIpAddress(net.minecraft.server.level.ServerPlayer player) {
		var remoteAddress = player.connection.getRemoteAddress();
		if (!(remoteAddress instanceof InetSocketAddress socketAddress)
				|| socketAddress.getAddress() == null) {
			return null;
		}
		String address = socketAddress.getAddress().getHostAddress();
		int scopeSeparator = address.indexOf('%');
		return scopeSeparator < 0 ? address : address.substring(0, scopeSeparator);
	}

	@Override
	public int maxPlayers(MinecraftServer server) {
		return server.getPlayerList().getMaxPlayers();
	}

	@Override
	public void warn(String message) {
		LOGGER.warn("{}", message);
	}

	public static int joinEventColorValue() {
		MinecraftServerRuntime<MinecraftServer> currentRuntime = activeRuntime;
		GameServerConfig config = currentRuntime == null ? null : currentRuntime.config();
		return config == null ? 0x55FF55 : Integer.parseInt(config.joinEventColorHex().substring(1), 16);
	}

	public static int leaveEventColorValue() {
		MinecraftServerRuntime<MinecraftServer> currentRuntime = activeRuntime;
		GameServerConfig config = currentRuntime == null ? null : currentRuntime.config();
		return config == null ? 0xFF5555 : Integer.parseInt(config.leaveEventColorHex().substring(1), 16);
	}

	public static int deathEventColorValue() {
		MinecraftServerRuntime<MinecraftServer> currentRuntime = activeRuntime;
		GameServerConfig config = currentRuntime == null ? null : currentRuntime.config();
		return config == null ? 0xAA0000 : Integer.parseInt(config.deathEventColorHex().substring(1), 16);
	}

	public static int advancementEventColorValue() {
		MinecraftServerRuntime<MinecraftServer> currentRuntime = activeRuntime;
		GameServerConfig config = currentRuntime == null ? null : currentRuntime.config();
		return config == null ? 0xAA55FF : Integer.parseInt(config.advancementEventColorHex().substring(1), 16);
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
		RelayConnection connection = runtime.connection();
		if (connection == null || colorHex == null) {
			return;
		}
		int color = Integer.parseInt(colorHex.substring(1), 16);
		String icon = "https://render.crafty.gg/3d/head/" + playerId;
		RelayConnection.SendResult result =
				connection.sendEvent(color, title, icon, image, content, author, authorColor);
		if (result == RelayConnection.SendResult.QUEUE_FULL) {
			LOGGER.warn("Could not send event because the outbound queue is full: {}", title);
		}
	}

	private void publishJoinEvent(net.minecraft.server.level.ServerPlayer player) {
		String playerName = Registry.displayNameFor(player.getUUID(), player.getGameProfile().getName());
		int roleColor = Registry.roleColorValueFor(player.getUUID());
		String content = playerName + " joined the game";
		GameServerConfig currentConfig = runtime.config();
		if (currentConfig == null) {
			return;
		}

		String colorHex = currentConfig.joinEventColorHex();
		int color = colorHex == null ? 0xFFFF55 : Integer.parseInt(colorHex.substring(1), 16);
		RelayConnection currentConnection = runtime.connection();
		String serverId = currentConnection == null ? currentConfig.serverId() : currentConnection.serverScope();
		String channel = currentConnection == null
				? BaselineProtocol.channelForScope(serverId, "general")
				: currentConnection.localChatChannel();
		String icon = "https://render.crafty.gg/3d/head/" + player.getUUID();
		BaselineEvent event = new BaselineEvent(serverId, currentConfig.serverName(), channel,
			color, "Player joined", icon, null, content, playerName, roleColor);
		runtime.messageHistory().add(event);
		player.sendSystemMessage(formatEvent(currentConfig, event));
		if (currentConnection != null && colorHex != null) {
			RelayConnection.SendResult result = currentConnection.sendEvent(
					color, "Player joined", icon, null, content, playerName, roleColor);
			if (result == RelayConnection.SendResult.ACCEPTED) {
				return;
			}
			if (result == RelayConnection.SendResult.QUEUE_FULL) {
				LOGGER.warn("Could not send event because the outbound queue is full: Player joined");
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

	@Override
	public void displayMessage(
			MinecraftServer server, GameServerConfig config, BaselineChatMessage message) {
		UUID playerId = message.user().minecraftUuid();
		if (BaselineProtocol.isOfflineChannel(message.channel())
				&& playerId != null && runtime.markOfflineWarning(playerId)) {
			var player = server.getPlayerList().getPlayer(playerId);
			if (player != null) {
				player.sendSystemMessage(sendWarning(config, config.language().baselineNotConnected()));
			}
		}
		server.getPlayerList().broadcastSystemMessage(formatMessage(config, message), false);
	}

	private void replayRecentMessages(
			net.minecraft.server.level.ServerPlayer player, GameServerConfig config) {
		if (config == null) {
			return;
		}
		for (BaselineProtocol.Frame frame : runtime.messageHistory().snapshot()) {
			switch (frame.type()) {
				case "CHAT" -> player.sendSystemMessage(formatMessage(config, BaselineProtocol.decodeChat(frame)));
				case "EVENT" -> player.sendSystemMessage(formatEvent(config, BaselineProtocol.decodeEvent(frame)));
				default -> LOGGER.warn("Ignoring unexpected frame in message history: {}", frame.type());
			}
		}
	}

	private Component formatMessage(GameServerConfig config, BaselineChatMessage message) {
		RelayConnection connection = runtime.connection();
		String displayName = message.user().displayName();
		int roleColor = message.user().roleColor() == null
				? 0xFFFFFF : Integer.parseInt(message.user().roleColor().substring(1), 16);
		var player = Component.literal(displayName)
				.withStyle(style -> style.withColor(roleColor));
		player = player.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
				playerHoverText(message, style.getColor()))));
		boolean offline = BaselineProtocol.isOfflineChannel(message.channel());
		String networkScope = connection == null ? "baseline" : connection.networkScope();
		String generalChannelName = connection == null ? "general" : connection.generalChannelName();
		String ownChannelName = connection == null
				? BaselineProtocol.channelForScope(config.serverId(), generalChannelName)
				: connection.localChatChannel();
		boolean ownChannel = message.channel().equals(ownChannelName);
		String labelText = offline ? "/" : ownChannel ? config.channelLabel()
				: BaselineProtocol.channelLabel(message.channel(), networkScope, generalChannelName);
		String colorHex = offline ? BaselineProtocol.OFFLINE_COLOR_HEX : ownChannel ? config.channelColorHex()
				: BaselineProtocol.channelColorHex(message.channel(), networkScope, generalChannelName);
		int color = Integer.parseInt(colorHex.substring(1), 16);
		Component label = Component.literal(labelText)
				.withStyle(style -> style.withColor(color)
						.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
								Component.literal(message.channel())
										.append(Component.literal("\n" + ChatTooltipText.channelOrigin(message))
												.withStyle(originStyle -> originStyle.withColor(ChatFormatting.DARK_GRAY)
													.withItalic(true))))));
		Component replyContext = Component.empty();
		if (message.replyToNickname() != null) {
			String replyText = message.replyToMessage() == null ? "" : message.replyToMessage();
			replyContext = Component.literal("(replying to " + message.replyToNickname() + ") ")
					.withStyle(style -> style.withColor(ChatFormatting.DARK_GRAY)
							.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(replyText))));
		}
		return Component.literal("[").append(label).append(Component.literal("] <"))
				.append(player).append(Component.literal("> "))
				.append(replyContext).append(formatChatText(message.message(), message.mentionColors()));
	}

	private Component playerHoverText(BaselineChatMessage message, TextColor nicknameColor) {
		return styledIdentityTooltip(ChatTooltipText.forChatMessage(message), nicknameColor);
	}

	private static Component styledIdentityTooltip(String tooltipText, TextColor nicknameColor) {
		String[] lines = tooltipText.split("\n");
		MutableComponent tooltip = Component.literal(lines[0]);
		if (nicknameColor != null) {
			tooltip = tooltip.withStyle(style -> style.withColor(nicknameColor));
		}
		for (int index = 1; index < lines.length; index++) {
			tooltip = tooltip.append(Component.literal("\n" + lines[index]).withStyle(ChatFormatting.GRAY));
		}
		return tooltip;
	}

	private MutableComponent formatChatText(String text, Map<String, String> mentionColors) {
		MutableComponent formatted = Component.empty();
		for (MarkdownParser.Segment segment : MarkdownParser.parse(text, mentionColors)) {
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

	@Override
	public void displayEvent(MinecraftServer server, GameServerConfig config, BaselineEvent event) {
		server.getPlayerList().broadcastSystemMessage(formatEvent(config, event), false);
	}

	@Override
	public void deliverPrivateMessage(MinecraftServer server, BaselinePrivateMessage message) {
		net.minecraft.server.level.ServerPlayer recipient =
				server.getPlayerList().getPlayer(message.recipientId());
		if (recipient == null) {
			return;
		}
		String senderNickname = Registry.displayNameFor(message.senderId(), message.senderName());
		String senderUsername = Registry.originalUsernameFor(message.senderId(), message.senderName());
		MutableComponent senderName = Component.literal(senderNickname)
				.withStyle(style -> style.withColor(PrivateMessageNameColor.limitSaturationAndLightness(
						Registry.roleColorValueFor(message.senderId()))))
				.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
							styledIdentityTooltip(
									ChatTooltipText.forMinecraftPlayer(senderNickname, senderUsername),
									style.getColor()))));
		MutableComponent prefix = Component.literal("[").withStyle(ChatFormatting.GRAY)
				.append(privateMessageLabel(message.sourceServerName()))
				.append(Component.literal("] <").withStyle(ChatFormatting.GRAY))
				.append(senderName)
				.append(Component.literal(" -> You>").withStyle(ChatFormatting.GRAY))
				.append(Component.literal(" ").withStyle(ChatFormatting.GRAY));
		recipient.sendSystemMessage(prefix.append(Component.literal(message.message()).withStyle(ChatFormatting.GRAY)));
	}

	@Override
	public void displayPrivateMessageResult(MinecraftServer server, BaselinePrivateMessageResult result) {
		net.minecraft.server.level.ServerPlayer sender = server.getPlayerList().getPlayer(result.senderId());
		if (sender != null) {
			LanguageConfig language = language(runtime.config());
			if (result.status().equals("sent")) {
				if (result.privateMessage() != null && result.recipientName() != null) {
					String recipientNickname = result.recipientId() == null
							? result.recipientName()
							: Registry.displayNameFor(result.recipientId(), result.recipientName());
					String recipientUsername = result.recipientId() == null
							? result.recipientName()
							: Registry.originalUsernameFor(result.recipientId(), result.recipientName());
					int recipientColor = result.recipientId() == null
							? 0xFFFFFF : Registry.roleColorValueFor(result.recipientId());
					MutableComponent recipientName = Component.literal(recipientNickname)
							.withStyle(style -> style.withColor(
									PrivateMessageNameColor.limitSaturationAndLightness(recipientColor)))
							.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
									styledIdentityTooltip(
											ChatTooltipText.forMinecraftPlayer(recipientNickname, recipientUsername),
											style.getColor()))));
					MutableComponent prefix = Component.literal("[").withStyle(ChatFormatting.GRAY)
							.append(privateMessageLabel(result.sourceServerName()))
							.append(Component.literal("] <You -> ").withStyle(ChatFormatting.GRAY))
							.append(recipientName)
							.append(Component.literal("> ").withStyle(ChatFormatting.GRAY));
					sender.sendSystemMessage(prefix.append(
							Component.literal(result.privateMessage()).withStyle(ChatFormatting.GRAY)));
				} else {
					sender.sendSystemMessage(Component.literal(language.privateMessageSent())
							.withStyle(ChatFormatting.GRAY));
				}
			} else {
				sender.sendSystemMessage(Component.literal(privateMessageError(language, result.status()))
						.withStyle(ChatFormatting.RED));
			}
		}
	}

	private static String privateMessageError(LanguageConfig language, String status) {
		return switch (status) {
			case "invalid_sender" -> language.privateMessageSenderUnavailable();
			case "invalid_target" -> language.privateMessageInvalidTarget();
			case "unavailable" -> language.privateMessageRecipientUnavailable();
			case "ambiguous" -> language.privateMessageRecipientAmbiguous();
			default -> language.privateMessageSendFailed();
		};
	}

	private Component privateMessageLabel(String sourceServerName) {
		return Component.literal("P")
				.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
						privateMessageLabelTooltip(sourceServerName))));
	}

	private Component privateMessageLabelTooltip(String sourceServerName) {
		return Component.literal("private message")
				.append(Component.literal("\n" + ChatTooltipText.privateMessageOrigin(sourceServerName))
						.withStyle(style -> style.withColor(ChatFormatting.DARK_GRAY).withItalic(true)));
	}

	private void registerPrivateMessageCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
		dispatcher.getRoot().getChildren().removeIf(command -> command.getName().equals("tell"));
		registerPrivateMessageCommand(dispatcher, "tell");
		registerPrivateMessageCommand(dispatcher, "whisper");
	}

	private void registerPrivateMessageCommand(
			CommandDispatcher<CommandSourceStack> dispatcher, String commandName) {
		dispatcher.register(Commands.literal(commandName)
				.then(Commands.argument("target", StringArgumentType.word())
						.suggests((context, builder) -> {
							RelayConnection connection = runtime.connection();
							return SharedSuggestionProvider.suggest(
									connection == null ? List.of()
											: connection.onlinePlayerSuggestions(builder.getRemaining()), builder);
						})
						.then(Commands.argument("message", StringArgumentType.greedyString())
								.executes(context -> {
									net.minecraft.server.level.ServerPlayer sender =
											context.getSource().getPlayerOrException();
    					RelayConnection connection = runtime.connection();
    					if (connection == null) {
    						sender.sendSystemMessage(Component.literal(
    								language(runtime.config()).privateMessagingUnavailable()));
										return 0;
									}
									RelayConnection.SendResult result;
									try {
										result = runtime.sendPrivateMessage(
												context.getSource().getServer(), sender.getUUID(),
												StringArgumentType.getString(context, "target"),
												StringArgumentType.getString(context, "message"));
    					} catch (IllegalArgumentException e) {
    						sender.sendSystemMessage(Component.literal(
    								language(runtime.config()).privateMessageInvalidTarget()));
										return 0;
									}
    					if (result != RelayConnection.SendResult.ACCEPTED) {
    						sender.sendSystemMessage(Component.literal(
    								language(runtime.config()).privateMessageSendFailed()));
										return 0;
									}
									return 1;
								}))));
	}

	private Component formatEvent(GameServerConfig config, BaselineEvent event) {
		RelayConnection connection = runtime.connection();
		if (event.title().equals("server_started")) {
			return MessageUtils.prependPipe(
					Component.literal("Server started").withStyle(ChatFormatting.GRAY), event.color());
		}
		if (event.title().equals("Player joined") && event.content() != null) {
			return event.author() == null
					? MessageUtils.prependPipe(
							Component.literal(event.content()).withStyle(ChatFormatting.GRAY), event.color())
					: MessageUtils.formatJoin(eventAuthorComponent(event.author(), event.authorColor()), event.color());
		}
		if (event.title().equals("Player left") && event.content() != null) {
			return event.author() == null
					? MessageUtils.prependPipe(
							Component.literal(event.content()).withStyle(ChatFormatting.GRAY), event.color())
					: MessageUtils.formatLeave(eventAuthorComponent(event.author(), event.authorColor()), event.color());
		}
		if (event.title().equals("Player died") && event.content() != null && !event.content().isBlank()) {
			return MessageUtils.prependPipe(formatDeathMessage(event), event.color());
		}
		var advancementMessageType = AdvancementMessageType.fromEventTitle(event.title());
		if (advancementMessageType.isPresent() && event.author() != null && event.content() != null) {
			return MessageUtils.prependPipe(
					formatAdvancementEvent(event, advancementMessageType.orElseThrow()), event.color());
		}
		String networkScope = connection == null ? "baseline" : connection.networkScope();
		String generalChannelName = connection == null ? "general" : connection.generalChannelName();
		String labelText = BaselineProtocol.channelLabel(event.channel(), networkScope, generalChannelName);
		String ownChannelName = connection == null
				? BaselineProtocol.channelForScope(config.serverId(), generalChannelName)
				: connection.localChatChannel();
		String channelColorHex = event.channel().equals(ownChannelName)
				? config.channelColorHex()
				: BaselineProtocol.channelColorHex(event.channel(), networkScope, generalChannelName);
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

	private Component formatAdvancementEvent(BaselineEvent event, AdvancementMessageType messageType) {
		AdvancementEventContent content = AdvancementEventContent.parse(event.content());
		Component author = eventAuthorComponent(event.author(), event.authorColor());
		String hoverText = content.description().isBlank() ? content.title() : content.description();
		Component advancementTitle = Component.literal("[" + content.title() + "]")
				.withStyle(style -> style.withColor(ChatFormatting.GRAY).withHoverEvent(
						new HoverEvent(HoverEvent.Action.SHOW_TEXT,
								Component.literal(hoverText).withStyle(ChatFormatting.GRAY))));
		return Component.translatable(messageType.translationKey(), author, advancementTitle)
				.withStyle(ChatFormatting.GRAY);
	}

	private Component eventAuthorComponent(String playerName, Integer roleColor) {
		return createHoverablePlayerName(playerName, roleColor == null ? 0xFFFFFF : roleColor);
	}

	public static Component createHoverablePlayerName(String playerName, int roleColor) {
		MutableComponent author = Component.literal(playerName).withColor(roleColor);
		return author.withStyle(style -> style.withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
				styledIdentityTooltip(ChatTooltipText.forMinecraftPlayer(playerName, null), style.getColor()))));
	}

	private Component formatDeathMessage(BaselineEvent event) {
		String content = event.content();
		String playerName = event.author();
		int nameStart = playerName == null ? -1 : content.indexOf(playerName);
		if (nameStart < 0) {
			return Component.literal(content).withStyle(ChatFormatting.GRAY);
		}

		return Component.literal(content.substring(0, nameStart)).withStyle(ChatFormatting.GRAY)
				.append(eventAuthorComponent(playerName, event.authorColor()))
				.append(Component.literal(content.substring(nameStart + playerName.length()))
						.withStyle(ChatFormatting.GRAY));
	}
}
