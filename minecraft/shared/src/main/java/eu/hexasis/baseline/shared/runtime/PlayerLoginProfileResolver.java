package eu.hexasis.baseline.shared.runtime;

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
		return eu.hexasis.baseline.server.runtime.PlayerLoginProfileResolver.awaitCentralResult(loginCheck);
	}

	static BaselinePlayerProfile cachedProfile(Cache cache, UUID playerId, boolean whitelistEnabled) {
		return eu.hexasis.baseline.server.runtime.PlayerLoginProfileResolver.cachedProfile(
				cache, playerId, whitelistEnabled);
	}

	static void applyCachedProfile(BaselinePlayerProfile profile, UUID playerId, String username) {
		eu.hexasis.baseline.server.runtime.PlayerLoginProfileResolver.applyCachedProfile(profile, playerId, username);
	}

	static void applyCentralProfile(BaselinePlayerLoginResult result) {
		eu.hexasis.baseline.server.runtime.PlayerLoginProfileResolver.applyCentralProfile(result);
	}
}