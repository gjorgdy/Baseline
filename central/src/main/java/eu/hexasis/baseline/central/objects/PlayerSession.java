package eu.hexasis.baseline.central.objects;

import java.util.UUID;

/** A persisted Baseline account presence interval; null end time means the session is active. */
public record PlayerSession(
		UUID userId,
		String serverId,
		long startedAtMillis,
		Long endedAtMillis,
		long lastSeenAtMillis,
		String ipAddress) {
	public long durationMillis(long nowMillis) {
		long end = endedAtMillis == null ? nowMillis : endedAtMillis;
		return Math.max(0, end - startedAtMillis);
	}

	@Override
	public String toString() {
		return "PlayerSession[userId=" + userId + ", serverId=" + serverId + ", startedAtMillis="
				+ startedAtMillis + ", endedAtMillis=" + endedAtMillis + ", lastSeenAtMillis="
				+ lastSeenAtMillis + ", ipAddress=[redacted]]";
	}
}