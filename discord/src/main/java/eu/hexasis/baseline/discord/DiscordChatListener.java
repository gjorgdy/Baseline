package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import net.dv8tion.jda.api.entities.EmbedType;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

final class DiscordChatListener extends ListenerAdapter {
	private static final String SOURCE_ID = "discord";
	private static final String SOURCE_NAME = "Discord";

	private final DiscordContext context;
	private final Consumer<String> inboundFrames;

	DiscordChatListener(DiscordContext context, Consumer<String> inboundFrames) {
		this.context = context;
		this.inboundFrames = inboundFrames;
	}

	@Override
	public void onMessageReceived(MessageReceivedEvent event) {
		if (!event.isFromGuild() || !event.getGuild().getId().equals(context.configuration().guildId())
				|| event.getAuthor().isBot()) {
			return;
		}
		try {
			String baselineChannel = baselineChannelFor(event.getChannel().getId());
			if (baselineChannel == null) {
				return;
			}
			var discordMessage = event.getMessage();
			String message = discordMessage.getContentDisplay();
			List<String> mediaUrls = new ArrayList<>();
			discordMessage.getAttachments().stream()
					.filter(DiscordChatListener::isPreviewAttachment)
					.map(attachment -> attachment.getUrl())
					.filter(DiscordChatListener::isPreviewMediaUrl)
					.forEach(mediaUrls::add);
			discordMessage.getEmbeds().stream()
					.map(DiscordChatListener::gifMediaUrl)
					.filter(DiscordChatListener::isPreviewMediaUrl)
					.forEach(mediaUrls::add);
			if (!mediaUrls.isEmpty()) {
				List<String> embeds = new ArrayList<>(mediaUrls.size());
				for (int index = 0; index < mediaUrls.size(); index++) {
					embeds.add("[[embed_" + index + "]](" + mediaUrls.get(index) + ")");
				}
				if (!message.isBlank()) {
					message += "\n";
				}
				message += String.join(" ", embeds);
			}
			if (message.isBlank()) {
				context.warnings().warn("Could not relay message from "
						+ event.getAuthor().getId()
						+ ": Discord provided no message content. Enable the Message Content Intent "
						+ "for the bot in the Discord Developer Portal.");
				return;
			}
			if (message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
				context.warnings().warn("Ignored message from " + event.getAuthor().getId()
						+ ": mapped Discord messages must be at most 2000 characters");
				return;
			}
			String discordId = event.getAuthor().getId();
			String displayName = event.getMember() == null
					? event.getAuthor().getName() : event.getMember().getEffectiveName();
			UUID stableId = UUID.nameUUIDFromBytes(("discord:" + discordId).getBytes(StandardCharsets.UTF_8));
			BaselineUser suppliedUser = new BaselineUser(stableId, displayName, Map.of("discord", discordId));
			BaselineUser resolvedUser = context.accounts().resolveChatUser(suppliedUser);
			if (resolvedUser.id().equals(stableId)) {
				resolvedUser = new BaselineUser(stableId, displayName, Map.of(), "#FFFFFF");
			}
			inboundFrames.accept(BaselineProtocol.encodeChat(new BaselineChatMessage(
					SOURCE_ID, SOURCE_NAME, baselineChannel, resolvedUser, message,
					"Discord", event.getAuthor().getName())));
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not relay Discord message: " + e.getMessage());
		} catch (RuntimeException e) {
			context.warnings().warn("Could not deliver Discord message to Baseline: " + e.getMessage());
		}
	}

	private static String gifMediaUrl(MessageEmbed embed) {
		boolean gifVideo = embed.getType() == EmbedType.GIFV
				|| (embed.getType() == EmbedType.VIDEO && isTenorUrl(embed.getUrl()));
		if (gifVideo && embed.getVideoInfo() != null) {
			String videoUrl = firstAvailableUrl(
					embed.getVideoInfo().getProxyUrl(), embed.getVideoInfo().getUrl());
			if (isPreviewMediaUrl(videoUrl)) {
				return videoUrl;
			}
		}
		if (embed.getImage() != null
				&& (embed.getType() == EmbedType.GIFV
						|| isGifUrl(embed.getImage().getUrl()) || isGifUrl(embed.getImage().getProxyUrl()))) {
			String imageUrl = firstAvailableUrl(
					embed.getImage().getUrl(), embed.getImage().getProxyUrl());
			if (isPreviewMediaUrl(imageUrl)) {
				return imageUrl;
			}
		}
		return null;
	}

	private static boolean isTenorUrl(String url) {
		if (url == null) {
			return false;
		}
		String normalizedUrl = url.toLowerCase(java.util.Locale.ROOT);
		return normalizedUrl.startsWith("https://tenor.com/")
				|| normalizedUrl.startsWith("http://tenor.com/")
				|| normalizedUrl.startsWith("https://www.tenor.com/")
				|| normalizedUrl.startsWith("http://www.tenor.com/");
	}

	private static String firstAvailableUrl(String preferredUrl, String fallbackUrl) {
		return preferredUrl == null ? fallbackUrl : preferredUrl;
	}

	private static boolean isGifUrl(String url) {
		return hasFileExtension(url, ".gif");
	}

	private static boolean isPreviewMediaUrl(String url) {
		return hasFileExtension(url, ".png", ".jpg", ".jpeg", ".gif", ".bmp", ".webp", ".mp4");
	}

	private static boolean hasFileExtension(String url, String... extensions) {
		if (url == null) {
			return false;
		}
		int end = url.length();
		int queryIndex = url.indexOf('?');
		if (queryIndex >= 0) {
			end = queryIndex;
		}
		int fragmentIndex = url.indexOf('#');
		if (fragmentIndex >= 0 && fragmentIndex < end) {
			end = fragmentIndex;
		}
		String mediaPath = url.substring(0, end).toLowerCase(java.util.Locale.ROOT);
		for (String extension : extensions) {
			if (mediaPath.endsWith(extension)) {
				return true;
			}
		}
		return false;
	}

	private static boolean isPreviewAttachment(net.dv8tion.jda.api.entities.Message.Attachment attachment) {
		String contentType = attachment.getContentType();
		if (contentType != null && contentType.toLowerCase(java.util.Locale.ROOT).startsWith("image/")) {
			return true;
		}
		String fileName = attachment.getFileName().toLowerCase(java.util.Locale.ROOT);
		return fileName.endsWith(".png") || fileName.endsWith(".jpg") || fileName.endsWith(".jpeg")
				|| fileName.endsWith(".gif") || fileName.endsWith(".bmp") || fileName.endsWith(".webp")
				|| (contentType != null && contentType.toLowerCase(java.util.Locale.ROOT).startsWith("video/mp4"))
				|| fileName.endsWith(".mp4");
	}

	private String baselineChannelFor(String discordChannelId) throws SQLException {
		for (var mapping : context.accounts().discordChannelMappings().entrySet()) {
			if (mapping.getValue().channelId().equals(discordChannelId)) {
				return mapping.getKey();
			}
		}
		return null;
	}
}
