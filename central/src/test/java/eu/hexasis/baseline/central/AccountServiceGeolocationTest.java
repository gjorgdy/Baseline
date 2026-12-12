package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.objects.PlayerSessionLocation;
import eu.hexasis.baseline.central.stores.AccountService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class AccountServiceGeolocationTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-GEO-001")
	void aggregatesSessionLocationsWithoutReturningPlayerOrIpIdentifiers() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("session-geography.sqlite"))) {
			UUID firstMinecraftId = UUID.randomUUID();
			UUID secondMinecraftId = UUID.randomUUID();
			UUID firstAccountId = accounts.create("First");
			UUID secondAccountId = accounts.create("Second");
			accounts.link(firstAccountId, "minecraft", firstMinecraftId.toString());
			accounts.link(secondAccountId, "minecraft", secondMinecraftId.toString());
			long startMillis = System.currentTimeMillis() - 10_000;
			String ipAddress = "8.8.8.8";
			accounts.updatePlayerSessions("survival", Map.of(
					firstMinecraftId, ipAddress, secondMinecraftId, ipAddress), startMillis);
			accounts.saveIpGeolocation(ipAddress,
					new IpGeolocation("San Jose", "California", "United States", "US", 37.3361, -121.8905),
					System.currentTimeMillis());

			List<PlayerSessionLocation> locations = accounts.playerSessionLocationsBetween(
					startMillis, System.currentTimeMillis() + 1, "survival");

			assertEquals(1, locations.size());
			PlayerSessionLocation location = locations.getFirst();
			assertEquals("San Jose", location.city());
			assertEquals("United States", location.country());
			assertEquals(37.3, location.latitude());
			assertEquals(-121.9, location.longitude());
			assertEquals(2, location.sessionCount());
			assertEquals(2, location.playerCount());
			assertFalse(location.toString().contains(ipAddress));
			assertFalse(location.toString().contains(firstAccountId.toString()));
			assertFalse(location.toString().contains(secondAccountId.toString()));

			long endedAtMillis = startMillis + 1_000;
			accounts.closePlayerSessions("survival", endedAtMillis);
			accounts.updatePlayerSessions("survival", Map.of(), endedAtMillis + TimeUnit.DAYS.toMillis(181));
			assertFalse(accounts.hasIpGeolocation(ipAddress));
		}
	}
}