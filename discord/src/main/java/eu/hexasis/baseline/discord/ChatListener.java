package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import eu.hexasis.baseline.protocol.DiscordEmoji;
import eu.hexasis.baseline.protocol.DiscordSticker;
import net.dv8tion.jda.api.entities.EmbedType;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageType;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.sticker.Sticker;
import net.dv8tion.jda.api.entities.sticker.StickerItem;
import net.dv8tion.jda.api.entities.User;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ChatListener extends ListenerAdapter {
	private static final String SOURCE_ID = "discord";
	private static final String SOURCE_NAME = "Discord";
	private static final Pattern CUSTOM_EMOJI_MENTION =
			Pattern.compile("<(a?):([A-Za-z0-9_]{2,32}):(\\d{17,20})>");
	private static final int MAX_REPLY_PREVIEW_LENGTH = 120;

	private final Context context;
	private final Consumer<String> inboundFrames;
	private final AttachmentUrlRefresher attachmentUrlRefresher;

	ChatListener(Context context, Consumer<String> inboundFrames) {
		this.context = context;
		this.inboundFrames = inboundFrames;
		this.attachmentUrlRefresher = new AttachmentUrlRefresher(context.configuration().token());
	}

	@Override
	public void onMessageReceived(MessageReceivedEvent event) {
		if (!event.isFromGuild() || !event.getGuild().getId().equals(context.configuration().guildId())
				|| event.getAuthor().isBot()) {
			return;
		}
		context.eventTasks().execute("relay Discord message from user " + event.getAuthor().getId(),
				() -> relayReceivedMessage(event));
	}

	private void relayReceivedMessage(MessageReceivedEvent event) throws SQLException {
		String baselineChannel = baselineChannelFor(event.getChannel().getId());
		if (baselineChannel == null) {
			return;
		}
		var discordMessage = event.getMessage();
		if (discordMessage.getType() != MessageType.INLINE_REPLY) {
			relayMessage(event, baselineChannel, null);
			return;
		}
		Message referencedMessage = discordMessage.getReferencedMessage();
		if (referencedMessage != null) {
			relayMessage(event, baselineChannel, referencedMessage);
			return;
		}
		var messageReference = discordMessage.getMessageReference();
		if (messageReference != null) {
			messageReference.resolve().queue(
					reply -> context.eventTasks().execute(
							"relay Discord reply from user " + event.getAuthor().getId(),
							() -> relayMessage(event, baselineChannel, reply)),
					failure -> {
						context.warnings().warnDiscordFailure("resolve Discord message reply", failure);
						context.eventTasks().execute("relay Discord reply without preview from user "
								+ event.getAuthor().getId(), () -> relayMessage(event, baselineChannel, null));
					});
			return;
		}
		relayMessage(event, baselineChannel, null);
	}

	private void relayMessage(MessageReceivedEvent event, String baselineChannel, Message referencedMessage)
			throws SQLException {
		var discordMessage = event.getMessage();
		String displayContent = replaceBaselineMentionNames(
				event, discordMessage.getContentDisplay(), discordMessage.getContentRaw());
		AttachmentRefreshResult refreshedMessage =
				attachmentUrlRefresher.refreshRawGifLinks(replaceCustomEmojiMentions(
						displayContent, discordMessage.getContentRaw()));
		String message = appendStickers(refreshedMessage.message(), discordMessage.getStickers());
		List<String> mediaUrls = new ArrayList<>(refreshedMessage.mediaUrls());
		discordMessage.getAttachments().stream()
				.filter(ChatListener::isPreviewAttachment)
				.map(attachment -> attachmentMediaUrl(attachment.getProxyUrl(), attachment.getUrl(),
						attachment.getFileName(), attachment.getContentType()))
				.filter(ChatListener::isPreviewMediaUrl)
				.forEach(mediaUrls::add);
		message = collectEmbedMediaAndRemoveSourceLinks(message, discordMessage.getEmbeds(), mediaUrls);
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
		String replyToNickname = null;
		String replyToMessage = null;
		if (referencedMessage != null) {
			var replyAuthor = referencedMessage.getAuthor();
			var replyMember = referencedMessage.getMember();
			String discordReplyName = replyMember == null
					? replyAuthor.getEffectiveName() : replyMember.getEffectiveName();
			AccountStore.LinkedAccount replyAccount = context.accounts().find("discord", replyAuthor.getId());
			String baselineNickname = replyAccount == null ? null : replyAccount.nickname();
			replyToNickname = replyNickname(baselineNickname, discordReplyName);
			replyToMessage = replyPreview(referencedMessage.getContentDisplay());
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
		List<String> messageChunks = MessageChunker.split(message, BaselineProtocol.MAX_MESSAGE_LENGTH);
		for (int index = 0; index < messageChunks.size(); index++) {
			String chunkReplyNickname = index == 0 ? replyToNickname : null;
			String chunkReplyPreview = index == 0 ? replyToMessage : null;
			inboundFrames.accept(BaselineProtocol.encodeChat(new BaselineChatMessage(
					SOURCE_ID, SOURCE_NAME, baselineChannel, resolvedUser, messageChunks.get(index),
					"Discord", event.getAuthor().getName(), chunkReplyNickname, chunkReplyPreview)));
		}
	}

	private String replaceBaselineMentionNames(
			MessageReceivedEvent event, String displayContent, String rawContent) throws SQLException {
		Map<String, String> visibleNames = new LinkedHashMap<>();
		Map<String, String> baselineNames = new LinkedHashMap<>();
		for (String discordId : DiscordMentionFormatter.discordUserIds(rawContent)) {
			Member member = event.getGuild().getMemberById(discordId);
			User user = event.getJDA().getUserById(discordId);
			if (member != null) {
				visibleNames.put(discordId, member.getEffectiveName());
			} else if (user != null) {
				visibleNames.put(discordId, user.getName());
			}
			AccountStore.LinkedAccount account = context.accounts().find("discord", discordId);
			if (account != null) {
				String baselineName = account.nickname() == null || account.nickname().isBlank()
						? discordId : account.nickname();
				baselineNames.put(discordId, baselineName);
			}
		}
		return DiscordMentionFormatter.toBaselineMentions(displayContent, rawContent, visibleNames, baselineNames);
	}

	static String replyNickname(String baselineNickname, String discordName) {
		String replyName = normalizeReplyText(baselineNickname);
		if (replyName.isEmpty()) {
			replyName = normalizeReplyText(discordName);
		}
		if (replyName.isEmpty()) {
			replyName = "Discord user";
		}
		return replyName;
	}

	static String replyPreview(String referencedContent) {
		String replyPreview = normalizeReplyText(referencedContent);
		int previewCodePoints = replyPreview.codePointCount(0, replyPreview.length());
		if (previewCodePoints > MAX_REPLY_PREVIEW_LENGTH) {
			int previewEnd = replyPreview.offsetByCodePoints(0, MAX_REPLY_PREVIEW_LENGTH);
			replyPreview = replyPreview.substring(0, previewEnd) + "...";
		}
		return replyPreview;
	}

	private static String normalizeReplyText(String text) {
		return text == null ? "" : text.strip().replaceAll("\\s+", " ");
	}

	private static String appendStickers(String message, List<StickerItem> stickers) {
		if (stickers.isEmpty()) {
			return message;
		}
		List<String> stickerMessages = stickers.stream()
				.map(sticker -> stickerMessage(sticker.getName(), sticker.getId(), sticker.getFormatType()))
				.toList();
		String messageContent = message == null ? "" : message.stripTrailing();
		return messageContent.isEmpty()
				? String.join(" ", stickerMessages)
				: messageContent + " " + String.join(" ", stickerMessages);
	}

	static String stickerMessage(String name, String id, Sticker.StickerFormat format) {
		String normalizedName = DiscordSticker.normalizeName(name);
		if (format == Sticker.StickerFormat.PNG || format == Sticker.StickerFormat.APNG) {
			return DiscordSticker.link(normalizedName, id, false);
		}
		if (format == Sticker.StickerFormat.GIF) {
			return DiscordSticker.link(normalizedName, id, true);
		}
		return "[Sticker: " + normalizedName + "]";
	}

	static String replaceCustomEmojiMentions(String displayContent, String rawContent) {
		if (displayContent == null || rawContent == null || displayContent.isEmpty() || rawContent.isEmpty()) {
			return displayContent;
		}
		StringBuilder convertedContent = new StringBuilder(displayContent);
		Matcher mentions = CUSTOM_EMOJI_MENTION.matcher(rawContent);
		int appliedLengthChange = 0;
		while (mentions.find()) {
			String visibleEmoji = ":" + mentions.group(2) + ":";
			int occurrence = countOccurrences(rawContent, visibleEmoji, mentions.start());
			int displayStart = occurrenceStart(displayContent, visibleEmoji, occurrence);
			if (displayStart < 0) {
				continue;
			}
			String marker = DiscordEmoji.link(mentions.group(2), mentions.group(3), !mentions.group(1).isEmpty());
			int adjustedStart = displayStart + appliedLengthChange;
			convertedContent.replace(adjustedStart, adjustedStart + visibleEmoji.length(), marker);
			appliedLengthChange += marker.length() - visibleEmoji.length();
		}
		return convertedContent.toString();
	}

	private static int countOccurrences(String text, String value, int beforeIndex) {
		int count = 0;
		for (int index = text.indexOf(value); index >= 0 && index < beforeIndex;
				index = text.indexOf(value, index + value.length())) {
			count++;
		}
		return count;
	}

	private static int occurrenceStart(String text, String value, int occurrence) {
		int index = -1;
		for (int found = 0; found <= occurrence; found++) {
			index = text.indexOf(value, index + 1);
			if (index < 0) {
				return -1;
			}
		}
		return index;
	}

	static String gifMediaUrl(MessageEmbed embed) {
		boolean gifProviderEmbed = isGifProviderUrl(embed.getUrl());
		if (embed.getVideoInfo() != null) {
			String originalVideoUrl = embed.getVideoInfo().getUrl();
			String proxyVideoUrl = embed.getVideoInfo().getProxyUrl();
			boolean gifProviderVideo = gifProviderEmbed
					|| isGifProviderUrl(originalVideoUrl)
					|| isGifProviderUrl(proxyVideoUrl);
			String videoUrl = gifProviderVideo
					? proxyUrlOrOriginal(originalVideoUrl, proxyVideoUrl)
					: proxyUrlOrOriginal(proxyVideoUrl, originalVideoUrl);
			if ((embed.getType() == EmbedType.GIFV || gifProviderVideo) && isPreviewMediaUrl(videoUrl)) {
				return videoUrl;
			}
		}
		if (embed.getImage() != null
				&& (embed.getType() == EmbedType.GIFV || gifProviderEmbed
						|| isGifProviderUrl(embed.getImage().getUrl())
						|| isGifProviderUrl(embed.getImage().getProxyUrl())
						|| isGifUrl(embed.getImage().getUrl()) || isGifUrl(embed.getImage().getProxyUrl()))) {
			String imageUrl = proxyUrlOrOriginal(
					embed.getImage().getProxyUrl(), embed.getImage().getUrl());
			if (isPreviewMediaUrl(imageUrl)) {
				return imageUrl;
			}
		}
		return null;
	}

	static String collectEmbedMediaAndRemoveSourceLinks(
			String message, List<MessageEmbed> embeds, List<String> mediaUrls) {
		List<String> resolvedSourceUrls = new ArrayList<>();
		for (MessageEmbed embed : embeds) {
			String mediaUrl = gifMediaUrl(embed);
			if (!isPreviewMediaUrl(mediaUrl)) {
				continue;
			}
			mediaUrls.add(mediaUrl);
			if (isGifProviderUrl(embed.getUrl())) {
				resolvedSourceUrls.add(embed.getUrl());
			}
		}
		return removeResolvedGifSourceLinks(message, resolvedSourceUrls);
	}

	private static String removeResolvedGifSourceLinks(String message, List<String> sourceUrls) {
		if (message == null || message.isBlank() || sourceUrls.isEmpty()) {
			return message;
		}
		String cleanedMessage = message;
		for (String sourceUrl : sourceUrls) {
			cleanedMessage = cleanedMessage.replace("<" + sourceUrl + ">", "").replace(sourceUrl, "");
		}
		return cleanedMessage.replaceAll("[\\t ]{2,}", " ")
				.replaceAll("[\\t ]+([.,;:!?])", "$1")
				.strip();
	}

	private static boolean isTenorUrl(String url) {
		return hasHostOrSubdomain(url, "tenor.com");
	}

	private static boolean isGiphyUrl(String url) {
		return hasHostOrSubdomain(url, "giphy.com");
	}

	private static boolean isKlipyUrl(String url) {
		return hasHostOrSubdomain(url, "klipy.com");
	}

	private static boolean isGifProviderUrl(String url) {
		return isTenorUrl(url) || isGiphyUrl(url) || isKlipyUrl(url);
	}

	private static boolean hasHostOrSubdomain(String url, String domain) {
		if (url == null || url.isBlank()) {
			return false;
		}
		try {
			URI uri = URI.create(url);
			String host = uri.getHost();
			return ("http".equalsIgnoreCase(uri.getScheme()) || "https".equalsIgnoreCase(uri.getScheme()))
					&& host != null
					&& (host.equalsIgnoreCase(domain)
							|| host.toLowerCase(java.util.Locale.ROOT).endsWith("." + domain));
		} catch (IllegalArgumentException e) {
			return false;
		}
	}

	static String attachmentMediaUrl(String proxyUrl, String originalUrl, String fileName, String contentType) {
		boolean gifAttachment = isGifUrl(originalUrl)
				|| (fileName != null && fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".gif"))
				|| (contentType != null && contentType.equalsIgnoreCase("image/gif"));
		return gifAttachment ? proxyUrlOrOriginal(proxyUrl, originalUrl) : originalUrl;
	}

	private static String proxyUrlOrOriginal(String proxyUrl, String originalUrl) {
		return proxyUrl == null || proxyUrl.isBlank() ? originalUrl : proxyUrl;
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
				BaselineChannelReference reference = BaselineChannelReference.parse(
						mapping.getKey(), context.globalChannel());
				return reference.serverId() == null ? context.globalChannel() : reference.format();
			}
		}
		return null;
	}
}
