package eu.hexasis.baseline.central.objects;

/** A Baseline channel and its display name. A null server ID denotes a global channel. */
public record Channel(String serverId, String channelId, String displayName) {
}