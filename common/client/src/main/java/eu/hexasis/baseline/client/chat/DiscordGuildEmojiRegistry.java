package eu.hexasis.baseline.client.chat;

import eu.hexasis.baseline.protocol.BaselineDiscordEmoji;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/** Holds the latest optional Discord guild emoji snapshot delivered to this client. */
public final class DiscordGuildEmojiRegistry {
	private static volatile Map<String, BaselineDiscordEmoji> emojis = Map.of();
	private static volatile long revision;

	private DiscordGuildEmojiRegistry() {
	}

	/** Replaces the current guild emoji snapshot. */
	public static void replaceSnapshot(List<BaselineDiscordEmoji> snapshot) {
		if (snapshot == null || snapshot.size() > BaselineProtocol.MAX_DISCORD_EMOJI_COUNT
				|| snapshot.stream().anyMatch(Objects::isNull)) {
			throw new IllegalArgumentException("Discord emoji snapshot exceeds the supported size");
		}
		Map<String, BaselineDiscordEmoji> indexed = new TreeMap<>();
		snapshot.stream()
				.sorted(Comparator.comparing(BaselineDiscordEmoji::name, String.CASE_INSENSITIVE_ORDER)
						.thenComparing(BaselineDiscordEmoji::id))
				.forEach(emoji -> indexed.putIfAbsent(emoji.name().toLowerCase(Locale.ROOT), emoji));
		emojis = Map.copyOf(indexed);
		revision++;
	}

	/** Clears the current guild emoji snapshot, for example when leaving a multiplayer server. */
	public static void clear() {
		emojis = Map.of();
		revision++;
	}

	/** Returns a revision that changes whenever the current snapshot is replaced or cleared. */
	public static long revision() {
		return revision;
	}

	/** Returns the custom guild emoji matching an alias, ignoring case. */
	public static BaselineDiscordEmoji findByName(String alias) {
		return alias == null ? null : emojis.get(alias.toLowerCase(Locale.ROOT));
	}

	/** Returns the current snapshot in deterministic alias order. */
	public static List<BaselineDiscordEmoji> snapshot() {
		List<BaselineDiscordEmoji> snapshot = new ArrayList<>(emojis.values());
		snapshot.sort(Comparator.comparing(BaselineDiscordEmoji::name, String.CASE_INSENSITIVE_ORDER)
				.thenComparing(BaselineDiscordEmoji::id));
		return List.copyOf(snapshot);
	}

	/** Returns completion entries for the currently registered guild emojis. */
	public static List<EmojiCompletion> completions() {
		return snapshot().stream()
				.map(emoji -> new EmojiCompletion(emoji.name(), null, emoji.imageUrl()))
				.toList();
	}
}