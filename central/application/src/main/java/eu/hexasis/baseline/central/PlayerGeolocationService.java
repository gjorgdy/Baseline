package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.IpGeolocation;
import eu.hexasis.baseline.central.stores.AccountService;
import eu.hexasis.baseline.protocol.BaselineIpAddress;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Asynchronously resolves public session IPs and stores only rounded location data. */
final class PlayerGeolocationService implements AutoCloseable {
	private static final System.Logger LOGGER = System.getLogger(PlayerGeolocationService.class.getName());
	private static final int MAX_PENDING_LOOKUPS = 1_000;
	private static final int MAX_LOOKUPS_PER_UTC_DAY = 900;
	private static final long LOOKUP_RETRY_MILLIS = TimeUnit.DAYS.toMillis(1);
	private static final long MIN_LOOKUP_INTERVAL_MILLIS = 1_000;
	private final AccountService accounts;
	private final IpGeolocationLookup lookup;
	private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
			1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(MAX_PENDING_LOOKUPS), runnable -> {
				Thread thread = new Thread(runnable, "baseline-ip-geolocation");
				thread.setDaemon(true);
				return thread;
			}, new ThreadPoolExecutor.AbortPolicy());
	private final ScheduledExecutorService retryScheduler = Executors.newSingleThreadScheduledExecutor(runnable -> {
		Thread thread = new Thread(runnable, "baseline-ip-geolocation-retry");
		thread.setDaemon(true);
		return thread;
	});
	private final Set<String> pendingLookups = ConcurrentHashMap.newKeySet();
	private final Map<String, Long> retryAfterMillis = new ConcurrentHashMap<>();
	private LocalDate quotaDay = LocalDate.now(ZoneOffset.UTC);
	private int lookupsToday;
	private long lastLookupStartedAtMillis;

	PlayerGeolocationService(AccountService accounts) {
		this(accounts, new IpGeolocationClient());
	}

	PlayerGeolocationService(AccountService accounts, IpGeolocationLookup lookup) {
		if (accounts == null || lookup == null) {
			throw new IllegalArgumentException("Geolocation dependencies must not be null");
		}
		this.accounts = accounts;
		this.lookup = lookup;
		retryScheduler.scheduleAtFixedRate(this::queueUnresolvedSessionAddresses, 0, 1, TimeUnit.DAYS);
	}

	void geolocate(List<String> ipAddresses) {
		for (String ipAddress : ipAddresses) {
			geolocate(ipAddress);
		}
	}

	private void geolocate(String ipAddress) {
		if (!isPublicAddress(ipAddress) || isInRetryPeriod(ipAddress) || !pendingLookups.add(ipAddress)) {
			return;
		}
		try {
			executor.execute(() -> lookupAndStore(ipAddress));
		} catch (RejectedExecutionException exception) {
			pendingLookups.remove(ipAddress);
		}
	}

	private void lookupAndStore(String ipAddress) {
		try {
			if (accounts.hasIpGeolocation(ipAddress)) {
				return;
			}
			if (!reserveDailyLookup()) {
				retryAfterMillis.put(ipAddress, nextUtcDayMillis());
				return;
			}
			waitForLookupInterval();
			Optional<IpGeolocation> location = lookup.lookup(ipAddress);
			if (location.isPresent()) {
				accounts.saveIpGeolocation(ipAddress, location.get(), System.currentTimeMillis());
				retryAfterMillis.remove(ipAddress);
			} else {
				retryAfterMillis.put(ipAddress, System.currentTimeMillis() + LOOKUP_RETRY_MILLIS);
			}
		} catch (InterruptedException exception) {
			Thread.currentThread().interrupt();
		} catch (Exception exception) {
			retryAfterMillis.put(ipAddress, System.currentTimeMillis() + LOOKUP_RETRY_MILLIS);
			LOGGER.log(System.Logger.Level.WARNING, "IP geolocation lookup failed");
		} finally {
			pendingLookups.remove(ipAddress);
		}
	}

	private void queueUnresolvedSessionAddresses() {
		try {
			geolocate(accounts.playerSessionIpAddressesWithoutGeolocation());
		} catch (Exception exception) {
			LOGGER.log(System.Logger.Level.WARNING, "Could not queue pending IP geolocation lookups");
		}
	}

	private boolean reserveDailyLookup() {
		synchronized (this) {
			LocalDate today = LocalDate.now(ZoneOffset.UTC);
			if (!today.equals(quotaDay)) {
				quotaDay = today;
				lookupsToday = 0;
			}
			if (lookupsToday >= MAX_LOOKUPS_PER_UTC_DAY) {
				return false;
			}
			lookupsToday++;
			return true;
		}
	}

	private void waitForLookupInterval() throws InterruptedException {
		long now = System.currentTimeMillis();
		long waitMillis = lastLookupStartedAtMillis + MIN_LOOKUP_INTERVAL_MILLIS - now;
		if (waitMillis > 0) {
			Thread.sleep(waitMillis);
		}
		lastLookupStartedAtMillis = System.currentTimeMillis();
	}

	private boolean isInRetryPeriod(String ipAddress) {
		long now = System.currentTimeMillis();
		Long retryAfter = retryAfterMillis.get(ipAddress);
		if (retryAfter != null && retryAfter > now) {
			return true;
		}
		if (retryAfter != null) {
			retryAfterMillis.remove(ipAddress, retryAfter);
		}
		if (retryAfterMillis.size() > 10_000) {
			retryAfterMillis.entrySet().removeIf(entry -> entry.getValue() <= now);
		}
		return false;
	}

	private static long nextUtcDayMillis() {
		return LocalDate.now(ZoneOffset.UTC).plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
	}

	private static boolean isPublicAddress(String ipAddress) {
		if (!BaselineIpAddress.isValid(ipAddress)) {
			return false;
		}
		try {
			InetAddress address = InetAddress.getByName(ipAddress);
			if (address.isAnyLocalAddress() || address.isLoopbackAddress() || address.isLinkLocalAddress()
					|| address.isSiteLocalAddress() || address.isMulticastAddress()) {
				return false;
			}
			if (address instanceof Inet4Address) {
				byte[] bytes = address.getAddress();
				int first = bytes[0] & 0xff;
				int second = bytes[1] & 0xff;
				int third = bytes[2] & 0xff;
				return first != 0 && first < 224
						&& !(first == 100 && second >= 64 && second <= 127)
						&& !(first == 192 && second == 0 && (third == 0 || third == 2))
						&& !(first == 198 && (second == 18 || second == 19 || (second == 51 && third == 100)))
						&& !(first == 203 && second == 0 && third == 113);
			}
			if (address instanceof Inet6Address) {
				byte[] bytes = address.getAddress();
				return (bytes[0] & 0xe0) == 0x20
						&& !(bytes[0] == 0x20 && bytes[1] == 0x01
								&& bytes[2] == 0x0d && bytes[3] == (byte) 0xb8);
			}
			return false;
		} catch (UnknownHostException exception) {
			return false;
		}
	}

	@Override
	public void close() {
		retryScheduler.shutdownNow();
		executor.shutdown();
		try {
			if (!executor.awaitTermination(10, TimeUnit.SECONDS)) {
				int abandonedLookups = executor.shutdownNow().size();
				LOGGER.log(System.Logger.Level.WARNING,
						"Geolocation shutdown timed out; cancelled " + abandonedLookups + " pending lookups");
			}
		} catch (InterruptedException exception) {
			int abandonedLookups = executor.shutdownNow().size();
			LOGGER.log(System.Logger.Level.WARNING,
					"Geolocation shutdown was interrupted; cancelled " + abandonedLookups + " pending lookups");
			Thread.currentThread().interrupt();
		}
	}
}