package eu.hexasis.baseline.central;

import com.google.gson.JsonObject;

import java.time.Clock;
import java.util.Arrays;
import java.util.Objects;

/** Keeps one-second packet and chat-message totals for the previous 24 hours. */
final class RelayTrafficMetrics {
	private static final int SECONDS_PER_HOUR = 60 * 60;
	private static final int SECONDS_PER_DAY = 24 * SECONDS_PER_HOUR;
	private final Clock clock;
	private final long[] bucketSeconds = new long[SECONDS_PER_DAY];
	private final long[] packetCounts = new long[SECONDS_PER_DAY];
	private final long[] messageCounts = new long[SECONDS_PER_DAY];
	private long latestSecond = Long.MIN_VALUE;
	private long packetsLastHour;
	private long packetsLastDay;
	private long messagesLastHour;
	private long messagesLastDay;

	RelayTrafficMetrics(Clock clock) {
		this.clock = Objects.requireNonNull(clock);
		Arrays.fill(bucketSeconds, Long.MIN_VALUE);
	}

	synchronized void record(String direction, String type) {
		long currentSecond = clock.instant().getEpochSecond();
		if (currentSecond < latestSecond) return;
		advanceTo(currentSecond);
		int bucket = (int) Math.floorMod(currentSecond, SECONDS_PER_DAY);
		packetCounts[bucket]++;
		packetsLastHour++;
		packetsLastDay++;
		if ("inbound".equals(direction) && "MESSAGE".equals(type)) {
			messageCounts[bucket]++;
			messagesLastHour++;
			messagesLastDay++;
		}
	}

	synchronized JsonObject statistics() {
		advanceTo(clock.instant().getEpochSecond());
		JsonObject statistics = new JsonObject();
		statistics.addProperty("messagesLastHour", messagesLastHour);
		statistics.addProperty("messagesLastDay", messagesLastDay);
		statistics.addProperty("packetsLastHour", packetsLastHour);
		statistics.addProperty("packetsLastDay", packetsLastDay);
		return statistics;
	}

	private void advanceTo(long currentSecond) {
		if (latestSecond == Long.MIN_VALUE) {
			latestSecond = currentSecond - 1;
		}
		if (currentSecond <= latestSecond) return;
		if (currentSecond - latestSecond >= SECONDS_PER_DAY) {
			Arrays.fill(bucketSeconds, Long.MIN_VALUE);
			Arrays.fill(packetCounts, 0);
			Arrays.fill(messageCounts, 0);
			packetsLastHour = 0;
			packetsLastDay = 0;
			messagesLastHour = 0;
			messagesLastDay = 0;
			latestSecond = currentSecond;
			bucketSeconds[(int) Math.floorMod(currentSecond, SECONDS_PER_DAY)] = currentSecond;
			return;
		}
		for (long second = latestSecond + 1; second <= currentSecond; second++) {
			long expiredHourSecond = second - SECONDS_PER_HOUR;
			int expiredHourBucket = (int) Math.floorMod(expiredHourSecond, SECONDS_PER_DAY);
			if (bucketSeconds[expiredHourBucket] == expiredHourSecond) {
				packetsLastHour -= packetCounts[expiredHourBucket];
				messagesLastHour -= messageCounts[expiredHourBucket];
			}
			int bucket = (int) Math.floorMod(second, SECONDS_PER_DAY);
			long previousSecond = bucketSeconds[bucket];
			if (previousSecond == second - SECONDS_PER_DAY) {
				packetsLastDay -= packetCounts[bucket];
				messagesLastDay -= messageCounts[bucket];
			}
			bucketSeconds[bucket] = second;
			packetCounts[bucket] = 0;
			messageCounts[bucket] = 0;
		}
		latestSecond = currentSecond;
	}
}