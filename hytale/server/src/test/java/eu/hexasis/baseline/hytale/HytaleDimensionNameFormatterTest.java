package eu.hexasis.baseline.hytale;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class HytaleDimensionNameFormatterTest {
	@Test
	@Tag("TestID=VCS-UT-HYT-021")
	void formatsOrbisAndPortalInstanceNamesWithoutGeneratedIds() {
		assertEquals("Orbis", HytaleDimensionNameFormatter.format("default"));
		assertEquals("Orbis", HytaleDimensionNameFormatter.format("worlds/default"));
		assertEquals("The Forgotten Temple",
				HytaleDimensionNameFormatter.format("instance-forgotten-temple-goblins"));
		assertEquals("Portals Goblins", HytaleDimensionNameFormatter.format(
				"instance-Portals-Portals Goblins-a 97b 38b 0-f 48d-4f 0b-a 78c-ea 7393ab 6376"));
		assertEquals("World 3 the End", HytaleDimensionNameFormatter.format("Worlds/World3_theEnd"));
	}
}