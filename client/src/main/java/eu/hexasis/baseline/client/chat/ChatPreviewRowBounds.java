package eu.hexasis.baseline.client.chat;

public final class ChatPreviewRowBounds {
	private ChatPreviewRowBounds() {
	}

	public static boolean hasReservedRows(int availableRowCount, int reservedRowCount) {
		return reservedRowCount > 0 && availableRowCount >= reservedRowCount;
	}
}