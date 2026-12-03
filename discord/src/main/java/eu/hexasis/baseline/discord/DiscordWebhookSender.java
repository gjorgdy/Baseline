package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import net.dv8tion.jda.api.EmbedBuilder;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.IncomingWebhookClient;
import net.dv8tion.jda.api.entities.WebhookClient;

import java.awt.Color;
import java.sql.SQLException;
import java.util.EnumSet;

final class DiscordWebhookSender {
	private final DiscordContext context;
	private final JDA jda;

	DiscordWebhookSender(DiscordContext context, JDA jda) {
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
		webhook.sendMessage(message.message())
				.setUsername(message.user().displayName())
				.setAvatarUrl(botAvatarUrl())
				.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
				.queue(ignored -> { },
						failure -> context.warnings().warnDiscordFailure(
								"send chat for " + message.channel(), failure));
	}

	void publishEvent(BaselineEvent event) {
		IncomingWebhookClient webhook = findWebhook(event.channel());
		if (webhook == null) {
			return;
		}
		boolean playerLifecycleEvent = isPlayerLifecycleEvent(event.title());
		String author = event.author();
		if (author == null) {
			author = legacyAdvancementAuthor(event.title(), event.content());
		}
		boolean advancementEvent = event.title().equals("Advancement earned") && author != null;
		if (author == null) {
			author = playerLifecycleEvent && event.content() != null
					? event.content() : event.sourceServerName();
		}
		EmbedBuilder embed = new EmbedBuilder()
				.setColor(new Color(event.color()))
				.setAuthor(author, null, event.icon() == null ? botAvatarUrl() : event.icon());
		if (!playerLifecycleEvent && !advancementEvent) {
			embed.setTitle(event.title());
		}
		if (!playerLifecycleEvent && event.content() != null && !event.content().isBlank()) {
			embed.setDescription(event.content());
		}
		if (event.image() != null) {
			embed.setThumbnail(event.image());
		}
		webhook.sendMessageEmbeds(embed.build())
				.setAllowedMentions(EnumSet.noneOf(Message.MentionType.class))
				.queue(
				ignored -> { },
				failure -> context.warnings().warnDiscordFailure(
						"send event for " + event.channel(), failure));
	}

	private static boolean isPlayerLifecycleEvent(String title) {
		return title.equals("Player joined") || title.equals("Player left") || title.equals("Player died");
	}

	private static String legacyAdvancementAuthor(String title, String content) {
		if (content == null || !content.contains(" earned ")) {
			return null;
		}
		int earnedIndex = content.indexOf(" earned ");
		String advancementTitle = content.substring(earnedIndex + " earned ".length());
		if (earnedIndex <= 0 || advancementTitle.isBlank()
				|| (!title.equals("Advancement earned") && !advancementTitle.equalsIgnoreCase(title))) {
			return null;
		}
		return content.substring(0, earnedIndex) + " has made the advancement";
	}

	private String botAvatarUrl() {
		return jda.getSelfUser().getEffectiveAvatarUrl();
	}

	private IncomingWebhookClient findWebhook(String baselineChannel) {
		try {
			DiscordAccountStore.DiscordChannelMapping mapping =
					context.accounts().discordChannelMappings().get(baselineChannel);
			if (mapping == null) {
				return null;
			}
			if (!mapping.hasWebhook()) {
				context.warnings().warn("Channel " + baselineChannel
						+ " has no configured webhook; run /baseline channel-link again to create one.");
				return null;
			}
			return WebhookClient.createClient(jda, mapping.webhookId(), mapping.webhookToken());
		} catch (SQLException e) {
			context.warnings().warn("Could not load Discord channel mappings: " + e.getMessage());
			return null;
		}
	}
}
