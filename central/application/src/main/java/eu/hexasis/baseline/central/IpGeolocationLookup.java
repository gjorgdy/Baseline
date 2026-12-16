package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.IpGeolocation;

import java.io.IOException;
import java.util.Optional;

/** Looks up approximate geographic data for one numeric IP address. */
@FunctionalInterface
interface IpGeolocationLookup {
	/**
	 * Looks up one numeric IP address.
	 *
	 * @param ipAddress numeric IPv4 or IPv6 address
	 * @return the approximate location, or empty when no location is available
	 * @throws IOException if the lookup transport fails
	 * @throws InterruptedException if the lookup is interrupted
	 */
	Optional<IpGeolocation> lookup(String ipAddress) throws IOException, InterruptedException;
}