package eu.hexasis.baseline.client.chat;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ChatPreviewRowBoundsTest {
	@Test
	@Tag("TestID=VCS-UT-OGP-001")
	void requiresReservedRowsAndEnoughAvailableRows() {
		assertFalse(ChatPreviewRowBounds.hasReservedRows(0, 0));
		assertFalse(ChatPreviewRowBounds.hasReservedRows(3, 0));
		assertFalse(ChatPreviewRowBounds.hasReservedRows(0, 1));
		assertFalse(ChatPreviewRowBounds.hasReservedRows(2, 3));
		assertTrue(ChatPreviewRowBounds.hasReservedRows(3, 3));
	}
}