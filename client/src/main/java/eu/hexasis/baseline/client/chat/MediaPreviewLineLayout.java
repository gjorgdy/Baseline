package eu.hexasis.baseline.client.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public final class MediaPreviewLineLayout {
	private MediaPreviewLineLayout() {
	}

	public static <T> List<T> appendReservedRows(List<T> messageLines, T reservedLine, int reservedRowCount) {
		Objects.requireNonNull(messageLines);
		Objects.requireNonNull(reservedLine);
		if (reservedRowCount < 0) {
			throw new IllegalArgumentException("Reserved row count cannot be negative.");
		}
		if (reservedRowCount == 0) {
			return List.copyOf(messageLines);
		}

		List<T> rows = new ArrayList<>(messageLines.size() + reservedRowCount);
		rows.addAll(messageLines);
		for (int index = 0; index < reservedRowCount; index++) {
			rows.add(reservedLine);
		}
		return List.copyOf(rows);
	}
}