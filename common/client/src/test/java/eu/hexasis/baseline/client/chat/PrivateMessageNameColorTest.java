package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class PrivateMessageNameColorTest {
	@Test
	@Tag("TestID=VCS-UT-PM-009")
	void limitsSaturationToSixtySixPercent() {
		assertEquals(0xD42B2B, PrivateMessageNameColor.limitSaturationAndLightness(0xFF0000));
	}

	@Test
	@Tag("TestID=VCS-UT-PM-010")
	void limitsLightnessToSixtySixPercent() {
		assertEquals(0xA8A8A8, PrivateMessageNameColor.limitSaturationAndLightness(0xFFFFFF));
	}

	@Test
	@Tag("TestID=VCS-UT-PM-011")
	void preservesColorsWithinTheLimits() {
		assertEquals(0x336699, PrivateMessageNameColor.limitSaturationAndLightness(0x336699));
	}
}