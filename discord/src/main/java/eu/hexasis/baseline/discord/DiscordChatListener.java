package eu.hexasis.baseline.discord;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.protocol.BaselineUser;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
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
			String message = event.getMessage().getContentDisplay();
			if (message.isBlank() || message.length() > BaselineProtocol.MAX_MESSAGE_LENGTH) {
				context.warnings().warn("Ignored message from " + event.getAuthor().getId()
						+ ": mapped Discord messages must be 1-2000 characters");
				return;
			}
			String discordId = event.getAuthor().getId();
			String displayName = event.getMember() == null
					? event.getAuthor().getName() : event.getMember().getEffectiveName();
			UUID stableId = UUID.nameUUIDFromBytes(("discord:" + discordId).getBytes(StandardCharsets.UTF_8));
			BaselineUser suppliedUser = new BaselineUser(stableId, displayName, Map.of("discord", discordId));
			BaselineUser resolvedUser = context.accounts().resolveChatUser(suppliedUser);
			inboundFrames.accept(BaselineProtocol.encodeChat(new BaselineChatMessage(
					SOURCE_ID, SOURCE_NAME, baselineChannel, resolvedUser, message)));
		} catch (SQLException | IllegalArgumentException e) {
			context.warnings().warn("Could not relay Discord message: " + e.getMessage());
		}
	}

	void publish(BaselineChatMessage message) {
		if (message.sourceServerId().equals(SOURCE_ID)) {
			return;
		}
		try {
			String channelId = context.accounts().discordChannelMappings().get(message.channel());
			if (channelId == null) {
				return;
			}
			var channel = context.guild().getTextChannelById(channelId);
			if (channel == null) {
				context.warnings().warn("Mapped Discord text channel " + channelId + " no longer exists; "
						+ message.channel() + " messages are not delivered");
				return;
			}
			String text = "**[" + message.channel() + "] " + message.user().displayName() + ":** "
					+ message.message();
			channel.sendMessage(text)
					.setAllowedMentions(java.util.EnumSet.noneOf(Message.MentionType.class))
					.queue(ignored -> { },
							failure -> context.warnings().warnDiscordFailure(
									"send to #" + channel.getName(), failure));
		} catch (SQLException e) {
			context.warnings().warn("Could not load Discord channel mappings: " + e.getMessage());
		}
	}

	private String baselineChannelFor(String discordChannelId) throws SQLException {
		for (Map.Entry<String, String> mapping : context.accounts().discordChannelMappings().entrySet()) {
			if (mapping.getValue().equals(discordChannelId)) {
				return mapping.getKey();
			}
		}
		return null;
	}
}
