package eu.hexasis.baseline.protocol;

/** An online/offline delta for one player, separate from the complete initial sync snapshot. */
public record BaselinePlayerPresence(BaselineOnlinePlayer player, boolean online) {
}