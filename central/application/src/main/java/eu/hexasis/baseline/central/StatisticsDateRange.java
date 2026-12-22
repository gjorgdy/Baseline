package eu.hexasis.baseline.central;

import eu.hexasis.baseline.central.stores.AccountService;

import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

record StatisticsDateRange(String range, long startMillis, long endMillis) {
	private static final long DAY_MILLIS = 24 * 60 * 60 * 1000L;
	private static final Map<String, Long> PRESET_RANGES = Map.of(
			"24h", DAY_MILLIS,
			"7d", 7 * DAY_MILLIS,
			"30d", 30 * DAY_MILLIS,
			"90d", 90 * DAY_MILLIS);

	static StatisticsDateRange resolve(String range, String startDate, String endDate, long nowMillis, String subject) {
		if ("custom".equals(range)) {
			if (startDate == null || startDate.isBlank() || endDate == null || endDate.isBlank()) {
				throw new IllegalArgumentException(subject + " custom range requires both startDate and endDate");
			}
			LocalDate start = parseDate(startDate, subject);
			LocalDate end = parseDate(endDate, subject);
			LocalDate today = Instant.ofEpochMilli(nowMillis).atZone(ZoneOffset.UTC).toLocalDate();
			if (end.isBefore(start)) {
				throw new IllegalArgumentException(subject + " startDate must not be after endDate");
			}
			if (end.isAfter(today)) {
				throw new IllegalArgumentException(subject + " endDate must not be in the future");
			}
			if (end.toEpochDay() - start.toEpochDay() >= 180) {
				throw new IllegalArgumentException(subject + " date range cannot exceed 180 days of retained history");
			}
			long startMillis = start.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli();
			long endMillis = Math.min(nowMillis,
					end.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli());
			if (startMillis < 0 || startMillis < Math.max(0, nowMillis - AccountService.RETENTION_PERIOD_MILLIS)
					|| startMillis >= endMillis) {
				throw new IllegalArgumentException(subject + " date range is invalid");
			}
			return new StatisticsDateRange(range, startMillis, endMillis);
		}

		if (startDate != null || endDate != null) {
			throw new IllegalArgumentException(subject + " startDate and endDate require range=custom");
		}
		if ("all".equals(range)) {
			return new StatisticsDateRange(range,
					Math.max(0, nowMillis - AccountService.RETENTION_PERIOD_MILLIS), nowMillis);
		}
		Long rangeMillis = PRESET_RANGES.get(range);
		if (rangeMillis == null) {
			throw new IllegalArgumentException(subject + " range must be all, 24h, 7d, 30d, 90d, or custom");
		}
		return new StatisticsDateRange(range, Math.max(0, nowMillis - rangeMillis), nowMillis);
	}

	private static LocalDate parseDate(String value, String subject) {
		try {
			return LocalDate.parse(value);
		} catch (DateTimeException exception) {
			throw new IllegalArgumentException(subject + " dates must use ISO-8601 yyyy-MM-dd format", exception);
		}
	}
}