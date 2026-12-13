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
import net.dv8tion.jda.api.entities.WebhookClient;
import net.dv8tion.jda.api.requests.restaction.WebhookMessageCreateAction;
import net.dv8tion.jda.api.utils.FileUpload;

import java.awt.Color;
import java.net.URI;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Consumer;

final class WebhookSender {
	private final Context context;
	private final JDA jda;

	WebhookSender(Context context, JDA jda) {
		this.context = context;
		this.jda = jda;
	}

	void publishChat(BaselineChatMessage message) {
		if (message.sourceServerId().equals("discord")) {
			return;
		}
		IncomingWebhookClient webhook = findWebhook(message.channel());
		if (webhook == null) {
			return;
		}
		createChatAction(webhook, message.message())
				.setUsername(message.user().displayName())
				.setAvatarUrl(chatAvatarUrl(message.user()))
				.setAllowedMentions(EnumSet.of(Message.MentionType.USER))
				.queue(ignored -> { },
						failure -> context.warnings().warnDiscordFailure(
								"send chat for " + message.channel(), failure));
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
		IncomingWebhookClient webhook = findWebhook(metadata.channel());
		if (webhook == null) {
			completion.accept(Optional.empty());
			return;
		}
		var action = webhook.sendFiles(FileUpload.fromData(upload.imageBytes(), metadata.fileName()))
				.setUsername(metadata.user().displayName())
				.setAvatarUrl(chatAvatarUrl(metadata.user()))
				.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class));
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
			completion.accept(mediaProxyUrl);
		}, failure -> {
			context.warnings().warnDiscordFailure("send image for " + metadata.channel(), failure);
			completion.accept(Optional.empty());
		});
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
		IncomingWebhookClient webhook = findWebhook(event.channel());
		if (webhook == null) {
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
		action.queue(
				ignored -> { },
				failure -> context.warnings().warnDiscordFailure(
						"send event for " + event.channel(), failure));
	}

	static String resolveEventAvatarUrl(String serverProfilePictureUrl, String fallbackAvatarUrl) {
		return serverProfilePictureUrl == null || serverProfilePictureUrl.isBlank()
				? fallbackAvatarUrl : serverProfilePictureUrl;
	}

	static MessageEmbed createEventEmbed(BaselineEvent event, String defaultAvatarUrl) {
		boolean playerLifecycleEvent = isPlayerLifecycleEvent(event.title());
		boolean playerJoinOrLeaveEvent = isPlayerJoinOrLeaveEvent(event.title());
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
		return isPlayerJoinOrLeaveEvent(title) || title.equals("Player died");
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

	private String chatAvatarUrl(BaselineUser user) {
		var minecraftUuid = user.minecraftUuid();
		return minecraftUuid == null
				? botAvatarUrl()
				: "https://render.crafty.gg/3d/head/" + minecraftUuid;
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
