package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineImageUpload;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.IncomingWebhookClient;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.WebhookClient;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.requests.ErrorResponse;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageCreateAction;
import net.dv8tion.jda.api.utils.FileUpload;

import java.awt.Color;
import java.net.URI;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

final class WebhookSender {
	private final Context context;
	private final JDA jda;
	private final WebhookDeliveryHistory deliveryHistory = new WebhookDeliveryHistory();
	private final ScheduledExecutorService retryExecutor = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "baseline-webhook-retry");
		thread.setDaemon(true);
		return thread;
	});
	private final Object deliveryMonitor = new Object();
	private final Set<Long> activeDeliveries = new HashSet<>();
	private boolean acceptingDeliveries = true;
	private boolean closed;

	WebhookSender(Context context, JDA jda) {
		this.context = context;
		this.jda = jda;
	}

	List<WebhookDeliverySnapshot> recentDeliveries() {
		return deliveryHistory.recent();
	}

	void close() {
		long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
		boolean interrupted = false;
		synchronized (deliveryMonitor) {
			acceptingDeliveries = false;
			while (!activeDeliveries.isEmpty() && System.nanoTime() < deadline) {
				long remainingMillis = Math.max(1, TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime()));
				try {
					deliveryMonitor.wait(remainingMillis);
				} catch (InterruptedException exception) {
					interrupted = true;
					break;
				}
			}
			closed = true;
			for (long deliveryId : activeDeliveries) {
				deliveryHistory.cancelled(deliveryId, "Discord delivery did not finish before shutdown");
				context.warnings().warn("Discord webhook delivery " + deliveryId
						+ " was cancelled after the shutdown drain timeout.");
			}
			activeDeliveries.clear();
		}
		retryExecutor.shutdownNow();
		if (interrupted) Thread.currentThread().interrupt();
	}

	void publishChat(BaselineChatMessage message) {
		if (message.sourceServerId().equals("discord")) {
			return;
		}
		long deliveryId = beginDelivery("Chat", message.channel());
		if (deliveryId < 0) return;
		sendChatAttempt(deliveryId, message, 1);
	}

	private void sendChatAttempt(long deliveryId, BaselineChatMessage message, int attempt) {
		try {
			IncomingWebhookClient webhook = findWebhook(message.channel());
			if (webhook == null) {
				rejectDelivery(deliveryId, attempt, "No webhook is mapped to this channel; configure or relink it.");
				return;
			}
			WebhookMessageCreateAction<Message> action = createChatAction(webhook, message.message())
					.setUsername(message.user().displayName())
					.setAllowedMentions(EnumSet.of(Message.MentionType.USER));
			String avatarUrl = chatAvatarUrl(message.user(), message.sourcePlatform());
			if (avatarUrl != null) {
				action.setAvatarUrl(avatarUrl);
			}
			action.queue(ignored -> completeDelivery(deliveryId, attempt),
					failure -> handleDeliveryFailure(deliveryId, attempt, "send chat", message.channel(), failure,
							() -> sendChatAttempt(deliveryId, message, attempt + 1)));
		} catch (RuntimeException exception) {
			handleDeliveryFailure(deliveryId, attempt, "send chat", message.channel(), exception,
					() -> sendChatAttempt(deliveryId, message, attempt + 1));
		}
	}

	private WebhookMessageCreateAction<Message> createChatAction(IncomingWebhookClient webhook, String message) {
		return XaeroWaypointMessage.parse(message)
				.<WebhookMessageCreateAction<Message>>map(waypoint -> webhook.sendMessageEmbeds(waypoint.toEmbed()))
				.orElseGet(() -> webhook.sendMessage(chatMessageContent(message)));
	}

	private String chatMessageContent(String message) {
		String normalizedMessage = DiscordMediaFormatter.toDiscordChatContent(
				BaselineProtocol.normalizeEscapedNewlines(message));
		try {
			List<BaselineUser> mentionUsers = context.accounts().list().stream()
					.map(WebhookSender::mentionUser)
					.filter(Objects::nonNull)
					.toList();
			return DiscordMentionFormatter.toDiscordMentions(normalizedMessage, mentionUsers);
		} catch (SQLException e) {
			context.warnings().warn("Could not load linked users for chat mentions: " + e.getMessage());
			return DiscordMentionFormatter.toDiscordMentions(normalizedMessage, List.of());
		}
	}

	private static BaselineUser mentionUser(AccountStore.LinkedAccount account) {
		Map<String, String> links = new LinkedHashMap<>();
		account.identities().forEach(identity -> links.put(identity.platform(), identity.externalId()));
		String discordId = links.get("discord");
		if (discordId == null) {
			return null;
		}
		String nickname = account.nickname() == null || account.nickname().isBlank()
				? discordId : account.nickname();
		return new BaselineUser(account.id(), nickname, links);
	}

	void publishImage(BaselineImageUpload upload, Consumer<Optional<String>> completion) {
		var metadata = upload.metadata();
		long deliveryId = beginDelivery("Image", metadata.channel());
		if (deliveryId < 0) {
			completion.accept(Optional.empty());
			return;
		}
		sendImageAttempt(deliveryId, upload, completion, 1);
	}

	private void sendImageAttempt(
			long deliveryId, BaselineImageUpload upload, Consumer<Optional<String>> completion, int attempt) {
		var metadata = upload.metadata();
		try {
			IncomingWebhookClient webhook = findWebhook(metadata.channel());
			if (webhook == null) {
				rejectDelivery(deliveryId, attempt, "No webhook is mapped to this channel; configure or relink it.");
				completion.accept(Optional.empty());
				return;
			}
			var action = webhook.sendFiles(FileUpload.fromData(upload.imageBytes(), metadata.fileName()))
					.setUsername(metadata.user().displayName())
					.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class));
			String avatarUrl = chatAvatarUrl(metadata.user(), "Minecraft");
			if (avatarUrl != null) {
				action.setAvatarUrl(avatarUrl);
			}
			if (metadata.caption() != null && !metadata.caption().isBlank()) {
				action.setContent(BaselineProtocol.normalizeEscapedNewlines(metadata.caption()));
			}
			action.queue(uploadedMessage -> {
				Optional<String> mediaProxyUrl = findDiscordMediaProxyUrl(uploadedMessage.getAttachments().stream()
						.map(Message.Attachment::getProxyUrl)
						.toList());
				if (mediaProxyUrl.isEmpty()) {
					context.warnings().warn("Discord accepted an image upload without returning a usable media proxy URL for "
							+ metadata.channel());
				}
				completeDelivery(deliveryId, attempt);
				completion.accept(mediaProxyUrl);
			}, failure -> handleDeliveryFailure(deliveryId, attempt, "send image", metadata.channel(), failure,
						() -> sendImageAttempt(deliveryId, upload, completion, attempt + 1),
						ignored -> completion.accept(Optional.empty())));
		} catch (RuntimeException exception) {
			handleDeliveryFailure(deliveryId, attempt, "send image", metadata.channel(), exception,
					() -> sendImageAttempt(deliveryId, upload, completion, attempt + 1),
					ignored -> completion.accept(Optional.empty()));
		}
	}

	static Optional<String> findDiscordMediaProxyUrl(List<String> proxyUrls) {
		if (proxyUrls == null) {
			return Optional.empty();
		}
		return proxyUrls.stream()
				.filter(Objects::nonNull)
				.filter(WebhookSender::isDiscordMediaProxyUrl)
				.findFirst();
	}

	private static boolean isDiscordMediaProxyUrl(String url) {
		try {
			URI uri = URI.create(url);
			return "https".equalsIgnoreCase(uri.getScheme())
					&& "media.discordapp.net".equalsIgnoreCase(uri.getHost())
					&& uri.getPort() == -1
					&& uri.getRawPath() != null
					&& uri.getRawPath().startsWith("/attachments/")
					&& url.length() <= BaselineProtocol.MAX_MESSAGE_LENGTH - "Shared an image: ".length();
		} catch (IllegalArgumentException exception) {
			return false;
		}
	}

	void publishEvent(BaselineEvent event) {
		long deliveryId = beginDelivery("Event", event.channel());
		if (deliveryId < 0) return;
		sendEventAttempt(deliveryId, event, 1);
	}

	private void sendEventAttempt(long deliveryId, BaselineEvent event, int attempt) {
		try {
			IncomingWebhookClient webhook = findWebhook(event.channel());
			if (webhook == null) {
				rejectDelivery(deliveryId, attempt, "No webhook is mapped to this channel; configure or relink it.");
				return;
			}
			String serverProfilePictureUrl = serverProfilePictureUrl(event.sourceServerId());
			MessageEmbed embed = createEventEmbed(
					event, resolveEventAvatarUrl(serverProfilePictureUrl, botAvatarUrl()));
			var action = webhook.sendMessageEmbeds(embed)
					.setUsername(event.sourceServerName())
					.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class));
			String avatarUrl = resolveEventAvatarUrl(serverProfilePictureUrl, null);
			if (avatarUrl != null) {
				action.setAvatarUrl(avatarUrl);
			}
			action.queue(ignored -> completeDelivery(deliveryId, attempt),
					failure -> handleDeliveryFailure(deliveryId, attempt, "send event", event.channel(), failure,
							() -> sendEventAttempt(deliveryId, event, attempt + 1)));
		} catch (RuntimeException exception) {
			handleDeliveryFailure(deliveryId, attempt, "send event", event.channel(), exception,
					() -> sendEventAttempt(deliveryId, event, attempt + 1));
		}
	}

	private long beginDelivery(String operation, String channel) {
		synchronized (deliveryMonitor) {
			if (!acceptingDeliveries || closed) return -1;
			long deliveryId = deliveryHistory.begin(operation, channel);
			activeDeliveries.add(deliveryId);
			return deliveryId;
		}
	}

	private void completeDelivery(long deliveryId, int attempt) {
		updateTerminalDelivery(deliveryId, attempt, "delivered", null);
	}

	private void rejectDelivery(long deliveryId, int attempt, String diagnostic) {
		if (updateTerminalDelivery(deliveryId, attempt, "rejected", diagnostic)) {
			context.warnings().warn(diagnostic + " Channel: " + safeChannelName(deliveryId));
		}
	}

	private String safeChannelName(long deliveryId) {
		return deliveryHistory.recent().stream()
				.filter(delivery -> delivery.id() == deliveryId)
				.map(WebhookDeliverySnapshot::channel)
				.findFirst().orElse("unknown");
	}

	private void handleDeliveryFailure(
			long deliveryId, int attempt, String operation, String channel, Throwable failure, Runnable retry) {
		handleDeliveryFailure(deliveryId, attempt, operation, channel, failure, retry, ignored -> { });
	}

	private void handleDeliveryFailure(long deliveryId, int attempt, String operation, String channel,
			Throwable failure, Runnable retry, Consumer<String> terminalCallback) {
		String permanentDiagnostic = permanentFailureDiagnostic(failure);
		if (permanentDiagnostic != null) {
			if (!updateTerminalDelivery(deliveryId, attempt, "rejected", permanentDiagnostic)) return;
			context.warnings().warn("Discord " + operation + " for " + channel + " was rejected. " + permanentDiagnostic);
			terminalCallback.accept(permanentDiagnostic);
			return;
		}
		if (attempt >= 3) {
			String diagnostic = "Discord did not accept the request after " + attempt
					+ " attempts; check network access and Discord service status.";
			if (!updateTerminalDelivery(deliveryId, attempt, "failed", diagnostic)) return;
			context.warnings().warn("Discord " + operation + " for " + channel + " failed after retries.");
			terminalCallback.accept(diagnostic);
			return;
		}

		String retryDiagnostic = "Temporary Discord or network failure; retrying automatically.";
		synchronized (deliveryMonitor) {
			if (closed || !activeDeliveries.contains(deliveryId)) return;
			deliveryHistory.retrying(deliveryId, attempt + 1, retryDiagnostic);
		}
		try {
			retryExecutor.schedule(() -> {
				if (isActiveDelivery(deliveryId)) retry.run();
			}, attempt, TimeUnit.SECONDS);
		} catch (RejectedExecutionException exception) {
			String diagnostic = "Discord retry could not be scheduled because the service is shutting down.";
			if (!updateTerminalDelivery(deliveryId, attempt, "failed", diagnostic)) return;
			terminalCallback.accept(diagnostic);
		}
	}

	private static String permanentFailureDiagnostic(Throwable failure) {
		if (failure instanceof ErrorResponseException exception) {
			ErrorResponse response = exception.getErrorResponse();
			if (response == ErrorResponse.MISSING_PERMISSIONS) {
				return "The bot lacks a channel permission; grant the required send, embed, or attachment permissions.";
			}
			if (response == ErrorResponse.MISSING_ACCESS) {
				return "The bot cannot access the target channel; check guild membership and channel visibility.";
			}
			if (response == ErrorResponse.UNKNOWN_WEBHOOK || response == ErrorResponse.UNKNOWN_CHANNEL) {
				return "The configured webhook or channel is missing; relink the channel from the admin panel.";
			}
			return "Discord permanently rejected the request (" + response.name()
					+ "); check the channel mapping and bot permissions.";
		}
		if (failure instanceof IllegalArgumentException || failure instanceof IllegalStateException) {
			return "The configured Discord request is invalid; check the channel mapping and message formatting.";
		}
		return null;
	}

	private boolean updateTerminalDelivery(long deliveryId, int attempt, String status, String diagnostic) {
		synchronized (deliveryMonitor) {
			if (!activeDeliveries.remove(deliveryId)) return false;
			switch (status) {
				case "delivered" -> deliveryHistory.delivered(deliveryId, attempt);
				case "rejected" -> deliveryHistory.rejected(deliveryId, attempt, diagnostic);
				default -> deliveryHistory.failed(deliveryId, attempt, diagnostic);
			}
			deliveryMonitor.notifyAll();
			return true;
		}
	}

	private boolean isActiveDelivery(long deliveryId) {
		synchronized (deliveryMonitor) {
			return !closed && activeDeliveries.contains(deliveryId);
		}
	}

	static String resolveEventAvatarUrl(String serverProfilePictureUrl, String fallbackAvatarUrl) {
		return serverProfilePictureUrl == null || serverProfilePictureUrl.isBlank()
				? fallbackAvatarUrl : serverProfilePictureUrl;
	}

	static MessageEmbed createEventEmbed(BaselineEvent event, String defaultAvatarUrl) {
		boolean playerLifecycleEvent = isPlayerLifecycleEvent(event.title());
		boolean playerJoinOrLeaveEvent = isPlayerJoinOrLeaveEvent(event.title());
		boolean dimensionChangeEvent = event.title().equals("Dimension changed");
		boolean deathEvent = event.title().equals("Player died");
		boolean serverLifecycleEvent = event.title().equals("server_started")
				|| event.title().equals("server_closed");
		String advancementPlayer = event.author() == null
				? legacyAdvancementPlayer(event.title(), event.content()) : event.author();
		String author;
		if (serverLifecycleEvent) {
			author = null;
		} else {
			author = deathEvent && event.content() != null && !event.content().isBlank()
					? event.content() : event.author();
		}
		if (author == null) {
			author = advancementPlayer;
		}
		if (author == null) {
			author = !serverLifecycleEvent && playerLifecycleEvent && event.content() != null
					? event.content() : event.sourceServerName();
		}
		if (playerJoinOrLeaveEvent) {
			author = playerJoinOrLeaveAuthor(event);
		} else if (dimensionChangeEvent) {
			author = dimensionChangedAuthor(event);
		}
		EmbedBuilder embed = new EmbedBuilder()
				.setColor(new Color(event.color()));
		if (!serverLifecycleEvent) {
			embed.setAuthor(author, null, event.icon() == null ? defaultAvatarUrl : event.icon());
		}
		if (!serverLifecycleEvent && !playerLifecycleEvent) {
			embed.setTitle(advancementEmbedTitle(event.title(), advancementPlayer));
		}
		if (serverLifecycleEvent) {
			String status = event.title().equals("server_started") ? "Server started" : "Server closed";
			embed.setDescription(status + " <t:" + java.time.Instant.now().getEpochSecond() + ":R>");
		} else if (!playerLifecycleEvent && event.content() != null && !event.content().isBlank()) {
			embed.setDescription(event.content());
		}
		if (event.image() != null) {
			embed.setImage(event.image());
		}
		return embed.build();
	}

	private static boolean isPlayerLifecycleEvent(String title) {
		return isPlayerJoinOrLeaveEvent(title)
				|| title.equals("Player died")
				|| title.equals("Dimension changed");
	}

	private static boolean isPlayerJoinOrLeaveEvent(String title) {
		return title.equals("Player joined") || title.equals("Player left");
	}

	private static String playerJoinOrLeaveAuthor(BaselineEvent event) {
		String action = event.title().equals("Player joined") ? "joined the game" : "left the game";
		if (event.author() == null || event.author().isBlank()) {
			return event.content() == null || event.content().isBlank() ? action : event.content();
		}
		return event.author() + " " + action;
	}

	private static String dimensionChangedAuthor(BaselineEvent event) {
		if (event.content() != null && !event.content().isBlank()) {
			return event.content();
		}
		return event.author() == null || event.author().isBlank()
				? event.sourceServerName() : event.author();
	}

	private static String advancementEmbedTitle(String title, String playerName) {
		if (playerName == null) {
			return title;
		}
		return switch (title) {
			case "Advancement earned" -> playerName + " has made the advancement";
			case "Goal reached" -> playerName + " has reached the goal";
			case "Challenge completed" -> playerName + " has completed the challenge";
			default -> title;
		};
	}

	private static String legacyAdvancementPlayer(String title, String content) {
		if (content == null || !content.contains(" earned ")) {
			return null;
		}
		int earnedIndex = content.indexOf(" earned ");
		String advancementTitle = content.substring(earnedIndex + " earned ".length());
		if (earnedIndex <= 0 || advancementTitle.isBlank()
				|| (!title.equals("Advancement earned") && !advancementTitle.equalsIgnoreCase(title))) {
			return null;
		}
		return content.substring(0, earnedIndex);
	}

	private String botAvatarUrl() {
		return jda.getSelfUser().getEffectiveAvatarUrl();
	}

	private String serverProfilePictureUrl(String serverId) {
		try {
			return context.accounts().serverProfilePictureUrl(serverId);
		} catch (SQLException e) {
			context.warnings().warn("Could not load profile picture for server " + serverId + ": " + e.getMessage());
			return null;
		}
	}

	private String chatAvatarUrl(BaselineUser user, String sourcePlatform) {
		String platformAvatarUrl = platformAvatarUrl(user, sourcePlatform);
		if (platformAvatarUrl != null) {
			return platformAvatarUrl;
		}
		String discordAvatarUrl = null;
		String discordId = user.links().get("discord");
		if (discordId != null) {
			Member member = context.guild().getMemberById(discordId);
			if (member != null) {
				discordAvatarUrl = member.getEffectiveAvatarUrl();
			} else {
				var discordUser = jda.getUserById(discordId);
				if (discordUser != null) {
					discordAvatarUrl = discordUser.getEffectiveAvatarUrl();
				}
			}
		}
		return resolveChatAvatarUrl(user, sourcePlatform, discordAvatarUrl);
	}

	static String resolveChatAvatarUrl(BaselineUser user, String sourcePlatform, String discordAvatarUrl) {
		String platformAvatarUrl = platformAvatarUrl(user, sourcePlatform);
		if (platformAvatarUrl != null) {
			return platformAvatarUrl;
		}
		return user.links().containsKey("discord") ? discordAvatarUrl : null;
	}

	private static String platformAvatarUrl(BaselineUser user, String sourcePlatform) {
		if (sourcePlatform == null) {
			return null;
		}
		if (sourcePlatform.equalsIgnoreCase("Minecraft")) {
			var minecraftUuid = user.minecraftUuid();
			if (minecraftUuid != null) {
				return "https://render.crafty.gg/3d/head/" + minecraftUuid;
			}
		}
		if (sourcePlatform.equalsIgnoreCase("Hytale")) {
			var hytaleUuid = user.hytaleUuid();
			if (hytaleUuid != null) {
				return "https://api.hytl.skin/headshot/" + hytaleUuid;
			}
		}
		return null;
	}

	private IncomingWebhookClient findWebhook(String baselineChannel) {
		try {
			BaselineChannelReference reference = BaselineChannelReference.parse(
					baselineChannel, context.globalChannel());
			AccountStore.ChannelMapping mapping =
					context.accounts().discordChannelMappings().get(reference.format());
			if (mapping == null) {
				return null;
			}
			if (!mapping.hasWebhook()) {
				context.warnings().warn("Channel " + reference.format()
						+ " has no configured webhook; run the channel link command again to create one.");
				return null;
			}
			return WebhookClient.createClient(jda, mapping.webhookId(), mapping.webhookToken());
		} catch (IllegalArgumentException e) {
			return null;
		} catch (SQLException e) {
			context.warnings().warn("Could not load Discord channel mappings: " + e.getMessage());
			return null;
		}
	}
}
