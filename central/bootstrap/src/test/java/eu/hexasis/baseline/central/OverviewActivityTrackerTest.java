package eu.hexasis.baseline.central;

import com.google.gson.JsonArray;
import eu.hexasis.baseline.protocol.BaselineOnlinePlayer;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class OverviewActivityTrackerTest {
	@Test
	@Tag("TestID=VCS-UT-OVW-001")
	void keepsTheNewestTwentyPlayerPresenceEvents() {
		OverviewActivityTracker activity = new OverviewActivityTracker(
				Clock.fixed(Instant.parse("2026-12-20T20:00:00Z"), ZoneOffset.UTC));
		for (int index = 1; index <= 25; index++) {
			BaselineOnlinePlayer player = new BaselineOnlinePlayer(
					"survival", UUID.nameUUIDFromBytes(Integer.toString(index).getBytes(StandardCharsets.UTF_8)),
					"Player " + index, "minecraft");
			activity.recordPlayerPresence(player, "Survival", index % 2 == 0);
		}

		JsonArray events = activity.snapshot().getAsJsonArray("recentPlayerActivity");
		assertEquals(OverviewActivityTracker.MAX_RECENT_PLAYER_EVENTS, events.size());
		assertEquals("Player 25", events.get(0).getAsJsonObject().get("playerName").getAsString());
		assertEquals("Player 6", events.get(events.size() - 1).getAsJsonObject().get("playerName").getAsString());
	}

	@Test
	@Tag("TestID=VCS-UT-OVW-002")
	void retainsOneHourOfMinuteAlignedPlayerCountSamples() {
		OverviewActivityTracker activity = new OverviewActivityTracker(
				Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));
		for (int minute = 0; minute <= 65; minute++) {
			activity.sampleOnlinePlayerCount(minute, minute * 60_000L);
		}

		JsonArray trend = activity.snapshot().getAsJsonArray("activityTrend");
		assertEquals(OverviewActivityTracker.MAX_PLAYER_TREND_SAMPLES, trend.size());
		assertEquals(5, trend.get(0).getAsJsonObject().get("onlinePlayers").getAsInt());
		assertEquals(65, trend.get(trend.size() - 1).getAsJsonObject().get("onlinePlayers").getAsInt());
		assertThrows(IllegalArgumentException.class, () -> activity.sampleOnlinePlayerCount(-1));
	}
}