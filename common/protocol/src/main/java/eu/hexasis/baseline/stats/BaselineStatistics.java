package eu.hexasis.baseline.stats;

/** A snapshot of the account and Discord-link totals stored by the central service. */
public record BaselineStatistics(
		long linkedAccounts,
		long linkedChannels,
		long linkedRoles,
		long parentRoles) {
}