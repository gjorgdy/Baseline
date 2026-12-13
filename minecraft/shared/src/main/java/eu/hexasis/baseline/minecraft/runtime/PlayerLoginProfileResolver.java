package eu.hexasis.baseline.minecraft.runtime;

import eu.hexasis.baseline.client.nickname.Registry;
import eu.hexasis.baseline.client.whitelist.Cache;
import eu.hexasis.baseline.protocol.BaselinePlayerLoginResult;
import eu.hexasis.baseline.protocol.BaselinePlayerProfile;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;

final class PlayerLoginProfileResolver {
	private PlayerLoginProfileResolver() {
	}

	static BaselinePlayerLoginResult awaitCentralResult(
			CompletableFuture<BaselinePlayerLoginResult> loginCheck)
			throws InterruptedException, ExecutionException {
		return loginCheck.get();
	}

	static BaselinePlayerProfile cachedProfile(Cache cache, UUID playerId, boolean whitelistEnabled) {
		if (cache == null || playerId == null) {
			return null;
		}
		return whitelistEnabled ? cache.whitelistedPlayer(playerId) : cache.player(playerId);
	}

	static void applyCachedProfile(BaselinePlayerProfile profile, UUID playerId, String username) {
		Registry.setNickname(playerId, profile.nickname() == null ? "" : profile.nickname());
		Registry.setRoleColor(playerId, profile.colour());
		Registry.setOriginalUsername(playerId, username);
	}

	static void applyCentralProfile(BaselinePlayerLoginResult result) {
		Registry.setNickname(result.playerId(), result.nickname() == null ? "" : result.nickname());
		Registry.setRoleColor(result.playerId(), result.colour());
		Registry.setOriginalUsername(result.playerId(), result.username());
		Registry.setRoles(result.playerId(), result.roles());
	}
}