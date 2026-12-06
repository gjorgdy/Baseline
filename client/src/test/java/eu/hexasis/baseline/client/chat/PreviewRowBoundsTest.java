package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class PreviewRowBoundsTest {
	@Test
	@Tag("TestID=VCS-UT-OGP-001")
	void requiresReservedRowsAndEnoughAvailableRows() {
		assertFalse(PreviewRowBounds.hasReservedRows(0, 0));
		assertFalse(PreviewRowBounds.hasReservedRows(3, 0));
		assertFalse(PreviewRowBounds.hasReservedRows(0, 1));
		assertFalse(PreviewRowBounds.hasReservedRows(2, 3));
		assertTrue(PreviewRowBounds.hasReservedRows(3, 3));
	}
}