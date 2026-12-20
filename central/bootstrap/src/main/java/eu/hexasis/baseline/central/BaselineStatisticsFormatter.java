package eu.hexasis.baseline.central;

import eu.hexasis.baseline.stats.BaselineStatistics;

/** Formats central statistics for CLI and admin-panel action responses. */
final class BaselineStatisticsFormatter {
	private BaselineStatisticsFormatter() {
	}

	static String summary(BaselineStatistics statistics) {
		return String.join(System.lineSeparator(),
				"Integration statistics",
				"  Linked accounts: " + statistics.linkedAccounts(),
				"  Linked channels: " + statistics.linkedChannels(),
				"  Linked roles: " + statistics.linkedRoles(),
				"  Parent roles: " + statistics.parentRoles());
	}
}