package eu.hexasis.baseline.hytale;

import com.hypixel.hytale.server.core.Message;
import eu.hexasis.baseline.client.chat.MarkdownParser;
import eu.hexasis.baseline.client.connection.RelayConnection;
import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineProtocol;
import eu.hexasis.baseline.server.config.GameServerConfig;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class HytaleChatFormatter {
	private static final String DEFAULT_CHAT_COLOR = "#CCCCCC";
	private static final String DARK_GRAY = "#555555";
	private static final String WHITE = "#FFFFFF";

	private HytaleChatFormatter() {
	}

	static Message format(GameServerConfig config, BaselineChatMessage message, RelayConnection connection) {
		String networkScope = connection == null ? "baseline" : connection.networkScope();
		String generalChannelName = connection == null ? "general" : connection.generalChannelName();
		String localChannel = connection == null
				? BaselineProtocol.channelForScope(config.serverId(), generalChannelName)
				: connection.localChatChannel();
		boolean offlineChannel = BaselineProtocol.isOfflineChannel(message.channel());
		boolean localChannelMessage = message.channel().equals(localChannel);
		String channelLabel = offlineChannel ? "/" : localChannelMessage ? config.channelLabel()
				: BaselineProtocol.channelLabel(message.channel(), networkScope, generalChannelName);
		String channelColor = offlineChannel ? BaselineProtocol.OFFLINE_COLOR_HEX
				: localChannelMessage ? config.channelColorHex()
				: BaselineProtocol.channelColorHex(message.channel(), networkScope, generalChannelName);

		List<Message> components = new ArrayList<>();
		components.add(Message.raw("[").color(WHITE));
		components.add(Message.raw(channelLabel).color(channelColor));
		components.add(Message.raw("] ").color(WHITE));
		components.add(Message.raw(message.user().displayName())
				.color(message.user().roleColor() == null ? WHITE : message.user().roleColor()));
		components.add(Message.raw(": ").color(WHITE));
		if (message.replyToNickname() != null) {
			components.add(Message.raw("(replying to " + message.replyToNickname() + ") ").color(DARK_GRAY));
		}
		for (MarkdownParser.Segment segment : MarkdownParser.parse(message.message(), message.mentionColors())) {
			components.add(formatSegment(segment));
		}
		return Message.join(components.toArray(Message[]::new));
	}

	private static Message formatSegment(MarkdownParser.Segment segment) {
		Message formatted = Message.raw(segment.text())
				.color(segment.color() == null ? DEFAULT_CHAT_COLOR : colorHex(segment.color()))
				.bold(segment.bold())
				.italic(segment.italic())
				.strikethrough(segment.strikethrough());
		if (segment.underlined()) {
			formatted.getFormattedMessage().underlined = true;
		}
		if (segment.link() != null) {
			formatted.link(segment.link());
		}
		return formatted;
	}

	private static String colorHex(int color) {
		return String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF);
	}
}