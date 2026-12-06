package eu.hexasis.baseline.client.whitelist;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class WhitelistCacheTest {
	private static final String SERVER_TOKEN = "server-secret-token";
	private static final UUID ALLOWED_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000931");
	private static final UUID OTHER_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000932");

	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-WLS-001")
	void persistsAndReloadsAllowlistOnlyForItsServerAndToken() throws Exception {
		Path cacheFile = temporaryDirectory.resolve("whitelist.json");
		Clock clock = Clock.fixed(Instant.ofEpochMilli(1_000), ZoneOffset.UTC);
		WhitelistCache cache = new WhitelistCache(cacheFile, "survival", SERVER_TOKEN, clock);
		cache.replaceAllowlist(Set.of(ALLOWED_PLAYER));

		WhitelistCache reloaded = new WhitelistCache(cacheFile, "survival", SERVER_TOKEN, clock);
		WhitelistCache wrongServer = new WhitelistCache(cacheFile, "creative", SERVER_TOKEN, clock);
		WhitelistCache wrongToken = new WhitelistCache(cacheFile, "survival", "other-token", clock);

		assertTrue(reloaded.allows(ALLOWED_PLAYER));
		assertFalse(reloaded.allows(OTHER_PLAYER));
		assertFalse(wrongServer.allows(ALLOWED_PLAYER));
		assertFalse(wrongToken.allows(ALLOWED_PLAYER));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-002")
	void rejectsMissingExpiredAndTamperedSnapshots() throws Exception {
		Path cacheFile = temporaryDirectory.resolve("whitelist.json");
		Clock createdAt = Clock.fixed(Instant.ofEpochMilli(1_000), ZoneOffset.UTC);
		WhitelistCache missing = new WhitelistCache(cacheFile, "survival", SERVER_TOKEN, createdAt);
		assertFalse(missing.allows(ALLOWED_PLAYER));
		missing.replaceAllowlist(Set.of(ALLOWED_PLAYER));

		Clock expiredAt = Clock.fixed(Instant.ofEpochMilli(3_601_001), ZoneOffset.UTC);
		WhitelistCache expired = new WhitelistCache(cacheFile, "survival", SERVER_TOKEN, expiredAt);
		assertFalse(expired.allows(ALLOWED_PLAYER));

		String tampered = Files.readString(cacheFile).replace(ALLOWED_PLAYER.toString(), OTHER_PLAYER.toString());
		Files.writeString(cacheFile, tampered);
		WhitelistCache invalid = new WhitelistCache(cacheFile, "survival", SERVER_TOKEN, createdAt);
		assertFalse(invalid.allows(ALLOWED_PLAYER));
		assertFalse(invalid.allows(OTHER_PLAYER));
	}
}