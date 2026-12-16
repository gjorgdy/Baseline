package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.stores.AccountService;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PlayerGeolocationServiceTest {
	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-GEO-004")
	void deduplicatesLookupsAndNeverSubmitsPrivateAddresses() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("queued-geography.sqlite"))) {
			UUID minecraftId = UUID.randomUUID();
			UUID accountId = accounts.create("Player");
			accounts.link(accountId, "minecraft", minecraftId.toString());
			accounts.updatePlayerSessions("survival", Map.of(minecraftId, "8.8.8.8"), System.currentTimeMillis());
			AtomicInteger lookupCount = new AtomicInteger();
			CountDownLatch lookupCompleted = new CountDownLatch(1);
			IpGeolocationLookup lookup = ipAddress -> {
				assertEquals("8.8.8.8", ipAddress);
				lookupCount.incrementAndGet();
				lookupCompleted.countDown();
				return Optional.of(new IpGeolocation("Mountain View", "California", "United States", "US",
						37.3861, -122.0839));
			};
			try (PlayerGeolocationService service = new PlayerGeolocationService(accounts, lookup)) {
				service.geolocate(List.of("8.8.8.8", "8.8.8.8", "127.0.0.1"));
				assertTrue(lookupCompleted.await(2, TimeUnit.SECONDS));
				long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
				while (!accounts.hasIpGeolocation("8.8.8.8") && System.nanoTime() < deadline) {
					Thread.sleep(10);
				}
				service.geolocate(List.of("8.8.8.8"));
				Thread.sleep(50);
			}

			assertEquals(1, lookupCount.get());
			assertTrue(accounts.hasIpGeolocation("8.8.8.8"));
		}
	}

	@Test
	@Tag("TestID=VCS-UT-GEO-006")
	void retriesRetainedSessionAddressesAfterServiceRestart() throws Exception {
		try (AccountService accounts = new AccountService(temporaryDirectory.resolve("recovered-geography.sqlite"))) {
			UUID minecraftId = UUID.randomUUID();
			UUID accountId = accounts.create("Player");
			accounts.link(accountId, "minecraft", minecraftId.toString());
			accounts.updatePlayerSessions("survival", Map.of(minecraftId, "1.1.1.1"), System.currentTimeMillis());
			CountDownLatch lookupCompleted = new CountDownLatch(1);
			IpGeolocationLookup lookup = ipAddress -> {
				assertEquals("1.1.1.1", ipAddress);
				lookupCompleted.countDown();
				return Optional.of(new IpGeolocation("Sydney", "New South Wales", "Australia", "AU",
						-33.8688, 151.2093));
			};
			try (PlayerGeolocationService service = new PlayerGeolocationService(accounts, lookup)) {
				assertTrue(lookupCompleted.await(2, TimeUnit.SECONDS));
				long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
				while (!accounts.hasIpGeolocation("1.1.1.1") && System.nanoTime() < deadline) {
					Thread.sleep(10);
				}
			}
			assertTrue(accounts.hasIpGeolocation("1.1.1.1"));
		}
	}
}