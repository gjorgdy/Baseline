package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.objects.IpGeolocation;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class IpGeolocationClientTest {
	@Test
	@Tag("TestID=VCS-UT-GEO-002")
	void decodesProviderLocationAndRoundsCoordinatesForPrivacy() {
		Optional<IpGeolocation> result = IpGeolocationClient.decodeResponse("""
				{"success":true,"city":"San Jose","region":"California","country":"United States",
				 "country_code":"US","latitude":37.3361,"longitude":-121.8905}
				""");

		assertTrue(result.isPresent());
		assertEquals("San Jose", result.get().city());
		assertEquals("California", result.get().region());
		assertEquals(37.3, result.get().latitude());
		assertEquals(-121.9, result.get().longitude());
	}

	@Test
	@Tag("TestID=VCS-UT-GEO-003")
	void ignoresFailedOrOutOfRangeProviderResults() {
		assertTrue(IpGeolocationClient.decodeResponse("{\"success\":false}").isEmpty());
		assertTrue(IpGeolocationClient.decodeResponse("""
				{"success":true,"country":"Nowhere","latitude":91,"longitude":0}
				""").isEmpty());
	}
}