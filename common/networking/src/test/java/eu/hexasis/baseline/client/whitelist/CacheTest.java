package eu.hexasis.baseline.client.whitelist;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CacheTest {
	private static final UUID ALLOWED_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000931");
	private static final UUID OTHER_PLAYER = UUID.fromString("00000000-0000-0000-0000-000000000932");

	@TempDir
	Path temporaryDirectory;

	@Test
	@Tag("TestID=VCS-UT-WLS-006")
	void persistsAuthorizedProfilesAsPlayerCacheEntries() throws Exception {
		Path cacheFile = temporaryDirectory.resolve("player_cache.json");
		Cache cache = new Cache(cacheFile);
		BaselinePlayerProfile allowedProfile = new BaselinePlayerProfile(ALLOWED_PLAYER, "Nickname", "#336699");
		cache.replacePlayers(List.of(allowedProfile));

		Cache reloaded = new Cache(cacheFile);
		JsonArray persistedProfiles = JsonParser.parseString(Files.readString(cacheFile)).getAsJsonArray();
		JsonObject persistedProfile = persistedProfiles.get(0).getAsJsonObject();

		assertEquals(Set.of("uuid", "nickname", "colour", "whitelisted"), persistedProfile.keySet());
		assertEquals(ALLOWED_PLAYER.toString(), persistedProfile.get("uuid").getAsString());
		assertEquals("Nickname", persistedProfile.get("nickname").getAsString());
		assertEquals("#336699", persistedProfile.get("colour").getAsString());
		assertTrue(persistedProfile.get("whitelisted").getAsBoolean());
		assertTrue(reloaded.allows(ALLOWED_PLAYER));
		assertEquals(allowedProfile, reloaded.player(ALLOWED_PLAYER));
		assertFalse(reloaded.allows(OTHER_PLAYER));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-017")
	void persistsDeniedPlayersForOfflineWhitelistChecks() throws Exception {
		Path cacheFile = temporaryDirectory.resolve("player_cache.json");
		Cache cache = new Cache(cacheFile);
		BaselinePlayerProfile deniedProfile = new BaselinePlayerProfile(OTHER_PLAYER, "Denied", "#663399");

		cache.updatePlayer(deniedProfile, false);

		JsonObject persistedProfile = JsonParser.parseString(Files.readString(cacheFile))
				.getAsJsonArray().get(0).getAsJsonObject();
		Cache reloaded = new Cache(cacheFile);

		assertEquals(Set.of("uuid", "nickname", "colour", "whitelisted"), persistedProfile.keySet());
		assertFalse(persistedProfile.get("whitelisted").getAsBoolean());
		assertFalse(reloaded.allows(OTHER_PLAYER));
		assertEquals(deniedProfile, reloaded.player(OTHER_PLAYER));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-018")
	void loadsLegacyPlayerCacheEntriesAsWhitelisted() throws Exception {
		Path cacheFile = temporaryDirectory.resolve("player_cache.json");
		Files.writeString(cacheFile,
				"[{\"uuid\":\"" + ALLOWED_PLAYER + "\",\"nickname\":\"Nickname\",\"colour\":\"#336699\"}]");

		Cache cache = new Cache(cacheFile);

		assertTrue(cache.allows(ALLOWED_PLAYER));
		assertEquals(new BaselinePlayerProfile(ALLOWED_PLAYER, "Nickname", "#336699"),
				cache.whitelistedPlayer(ALLOWED_PLAYER));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-007")
	void removesRevokedPlayersAndIgnoresMalformedCacheFiles() throws Exception {
		Path cacheFile = temporaryDirectory.resolve("player_cache.json");
		Cache cache = new Cache(cacheFile);
		cache.replacePlayers(List.of(new BaselinePlayerProfile(ALLOWED_PLAYER, null, "#FFFFFF")));

		Set<UUID> revokedPlayers = cache.replacePlayers(List.of());
		assertEquals(Set.of(ALLOWED_PLAYER), revokedPlayers);
		assertFalse(cache.allows(ALLOWED_PLAYER));

		Files.writeString(cacheFile, "[{\"uuid\":\"invalid\",\"nickname\":null,\"colour\":\"#FFFFFF\"}]");
		Cache invalid = new Cache(cacheFile);
		assertFalse(invalid.allows(ALLOWED_PLAYER));
		assertFalse(invalid.allows(OTHER_PLAYER));
	}

	@Test
	@Tag("TestID=VCS-UT-WLS-016")
	void doesNotLoadOrMoveLegacyPlayerCache() throws Exception {
		Path legacyCacheFile = temporaryDirectory.resolve("player_cache.json");
		Path cacheFile = temporaryDirectory.resolve("baseline").resolve("player_cache.json");
		Files.writeString(legacyCacheFile,
				"[{\"uuid\":\"" + ALLOWED_PLAYER + "\",\"nickname\":\"Nickname\",\"colour\":\"#336699\"}]");

		Cache cache = new Cache(cacheFile);

		assertFalse(cache.allows(ALLOWED_PLAYER));
		assertFalse(Files.exists(cacheFile));
		assertTrue(Files.exists(legacyCacheFile));
	}
}