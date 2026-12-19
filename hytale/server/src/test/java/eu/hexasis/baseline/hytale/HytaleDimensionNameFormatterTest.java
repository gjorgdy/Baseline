package eu.hexasis.baseline.hytale;

import eu.hexasis.baseline.client.config.ConfigCategory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class HytaleDimensionNameFormatterTest {
	private static final ConfigCategory DEFAULT_DIMENSIONS = ConfigCategory.of(Map.of(
			"default", "Orbis",
			"*forgotten-temple*", "The Forgotten Temple"));

	@Test
	@Tag("TestID=VCS-UT-HYT-021")
	void formatsOrbisAndPortalInstanceNamesWithoutGeneratedIds() {
		assertEquals("Orbis", HytaleDimensionNameFormatter.format("default", DEFAULT_DIMENSIONS));
		assertEquals("Orbis", HytaleDimensionNameFormatter.format("worlds/default", DEFAULT_DIMENSIONS));
		assertEquals("The Forgotten Temple",
				HytaleDimensionNameFormatter.format("instance-forgotten-temple-goblins", DEFAULT_DIMENSIONS));
		assertEquals("Portals Goblins", HytaleDimensionNameFormatter.format(
				"instance-Portals-Portals Goblins-a 97b 38b 0-f 48d-4f 0b-a 78c-ea 7393ab 6376",
				ConfigCategory.empty()));
		assertEquals("World 3 the End",
				HytaleDimensionNameFormatter.format("Worlds/World3_theEnd", ConfigCategory.empty()));
	}

	@Test
	@Tag("TestID=VCS-UT-HYT-024")
	void appliesConfiguredExactAndWildcardDimensionNames() {
		ConfigCategory dimensions = ConfigCategory.of(Map.of(
				"default", "Orbis",
				"*default*", "Generic default",
				"*temple*", "Temple",
				"*forgotten-temple*", "The Forgotten Temple",
				"?orld3_theEnd", "Configured End"));

		assertEquals("Orbis", HytaleDimensionNameFormatter.format("worlds/default", dimensions));
		assertEquals("The Forgotten Temple",
				HytaleDimensionNameFormatter.format("instance-forgotten-temple-goblins", dimensions));
		assertEquals("The Forgotten Temple",
				HytaleDimensionNameFormatter.format("INSTANCE-FORGOTTEN-TEMPLE-GOBLINS", dimensions));
		assertEquals("Configured End", HytaleDimensionNameFormatter.format("Worlds/World3_theEnd", dimensions));
		assertEquals("Portals Goblins", HytaleDimensionNameFormatter.format(
				"instance-Portals-Portals Goblins-a 97b 38b 0-f 48d-4f 0b-a 78c-ea 7393ab 6376",
				ConfigCategory.empty()));
	}
}