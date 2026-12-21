package eu.hexasis.baseline.central.stores;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

final class ServerIdValidationTest {
	@Test
	@Tag("TestID=VCS-UT-SRV-002")
	void reservesImageShareSuffixForSyntheticRelaySources() {
		assertDoesNotThrow(() -> AccountService.validateServerId("survival"));
		assertThrows(IllegalArgumentException.class,
				() -> AccountService.validateServerId("survival" + AccountService.IMAGE_SHARE_SERVER_ID_SUFFIX));
	}
}