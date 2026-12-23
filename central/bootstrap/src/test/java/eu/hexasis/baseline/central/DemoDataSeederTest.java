package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.central.stores.SqliteAccountRepository;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DemoDataSeederTest {
	@Test
	@Tag("TestID=VCS-UT-WPD-001")
	void seedsManyLinkedPlayersServersAndAuditEntriesIntoTheInMemoryRepository() throws Exception {
		try (AccountService accounts = new AccountService(SqliteAccountRepository.inMemory(), "baseline", "general")) {
			var serverTokens = DemoDataSeeder.seed(accounts);

			assertEquals(DemoDataSeeder.PLAYER_COUNT, accounts.list().size());
			assertEquals(DemoDataSeeder.SERVER_COUNT, serverTokens.size());
			assertEquals(DemoDataSeeder.SERVER_COUNT, accounts.serverDisplayNames().size());
			assertEquals(DemoDataSeeder.AUDIT_ENTRY_COUNT, accounts.recentAdminActions().size());
			long rangeStartMillis = System.currentTimeMillis() - Duration.ofDays(7).toMillis();
			long rangeEndMillis = System.currentTimeMillis() + 1_000;
			assertEquals(DemoDataSeeder.LOCATION_COUNT,
					accounts.playerSessionLocationsBetween(rangeStartMillis, rangeEndMillis, null).size());
			assertEquals(accounts.channels().size(), accounts.discordChannelMappings().size());
			assertEquals(DemoDataSeeder.DISCORD_ROLE_COUNT, accounts.discordRoleMappings().size());
			assertEquals(DemoDataSeeder.DISCORD_ACCOUNT_COUNT, accounts.list().stream()
					.filter(account -> account.links().stream().anyMatch(link -> link.platform().equals("discord")))
					.count());
		}
	}
}