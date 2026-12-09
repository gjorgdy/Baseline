package eu.hexasis.baseline.central;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

/** Caches external usernames and coalesces concurrent lookups for the same identity. */
final class ExternalUsernameCache {
	private static final long USERNAME_CACHE_MILLIS = TimeUnit.HOURS.toMillis(1);
	private static final long MISSING_USERNAME_CACHE_MILLIS = TimeUnit.MINUTES.toMillis(5);

	private final Function<String, CompletableFuture<Optional<String>>> resolver;
	private final Map<String, Optional<String>> usernames = new HashMap<>();
	private final Map<String, Long> expirationTimes = new HashMap<>();
	private final Set<String> lookupsInProgress = new HashSet<>();

	ExternalUsernameCache(Function<String, CompletableFuture<Optional<String>>> resolver) {
		this.resolver = resolver;
	}

	synchronized String cachedOrResolve(String externalId) {
		Long expiresAt = expirationTimes.get(externalId);
		if (expiresAt != null && System.nanoTime() - expiresAt < 0) {
			return usernames.get(externalId).orElse(null);
		}
		if (expiresAt != null) {
			usernames.remove(externalId);
			expirationTimes.remove(externalId);
		}
		if (lookupsInProgress.add(externalId)) {
			try {
				CompletableFuture<Optional<String>> lookup = resolver.apply(externalId);
				if (lookup == null) {
					cacheLookupResult(externalId, null, new IllegalStateException("Username lookup returned no result"));
				} else {
					lookup.whenComplete((username, failure) -> cacheLookupResult(externalId, username, failure));
				}
			} catch (RuntimeException exception) {
				cacheLookupResult(externalId, null, exception);
			}
		}
		return null;
	}

	private synchronized void cacheLookupResult(String externalId, Optional<String> username, Throwable failure) {
		lookupsInProgress.remove(externalId);
		Optional<String> resolvedUsername = failure == null && username != null
				? username.filter(value -> !value.isBlank()) : Optional.empty();
		usernames.put(externalId, resolvedUsername);
		long cacheDuration = resolvedUsername.isPresent()
				? USERNAME_CACHE_MILLIS : MISSING_USERNAME_CACHE_MILLIS;
		expirationTimes.put(externalId, System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(cacheDuration));
	}
}