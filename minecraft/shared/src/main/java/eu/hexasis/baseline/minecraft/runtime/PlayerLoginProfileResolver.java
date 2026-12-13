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

	static boolean applyCachedProfile(
			Cache cache, UUID playerId, String username, boolean whitelistEnabled) {
		if (cache == null || playerId == null) {
			return false;
		}
		BaselinePlayerProfile profile = whitelistEnabled
				? cache.whitelistedPlayer(playerId) : cache.player(playerId);
		if (profile == null) {
			return false;
		}
		Registry.setNickname(playerId, profile.nickname() == null ? "" : profile.nickname());
		Registry.setRoleColor(playerId, profile.colour());
		Registry.setOriginalUsername(playerId, username);
		return true;
	}
}