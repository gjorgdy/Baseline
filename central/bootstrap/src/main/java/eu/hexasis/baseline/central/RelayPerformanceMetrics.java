package eu.hexasis.baseline.central;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;

final class RelayPerformanceMetrics {
	private static final int SAMPLE_CAPACITY = 4096;

	private final SampleWindow messageProcessing = new SampleWindow();
	private final SampleWindow relayFanout = new SampleWindow();
	private final ThreadLocal<ProcessingSample> currentProcessing = new ThreadLocal<>();

	void beginMessageProcessing(long startedAtNanos) {
		currentProcessing.set(new ProcessingSample(startedAtNanos));
	}

	void finishMessageProcessing() {
		ProcessingSample sample = currentProcessing.get();
		if (sample == null) {
			return;
		}
		currentProcessing.remove();
		long elapsedNanos = System.nanoTime() - sample.startedAtNanos - sample.relayFanoutNanos;
		messageProcessing.record(Math.max(0, elapsedNanos));
	}

	void recordRelayFanout(long elapsedNanos) {
		relayFanout.record(elapsedNanos);
		ProcessingSample sample = currentProcessing.get();
		if (sample != null) {
			sample.relayFanoutNanos += elapsedNanos;
		}
	}

	Snapshot snapshot() {
		return new Snapshot(messageProcessing.snapshot(), relayFanout.snapshot());
	}

	record Snapshot(MetricSnapshot messageProcessing, MetricSnapshot relayFanout) {
		String summary() {
			return "message processing " + messageProcessing.describe()
					+ "; relay fan-out/enqueue " + relayFanout.describe();
		}
	}

	record MetricSnapshot(long totalSamples, int recentSamples, long p50Nanos, long p95Nanos, long p99Nanos) {
		String describe() {
			return String.format(Locale.ROOT,
					"p50=%.3f us p95=%.3f us p99=%.3f us (recent=%d, total=%d)",
					p50Nanos / 1_000.0, p95Nanos / 1_000.0, p99Nanos / 1_000.0, recentSamples, totalSamples);
		}
	}

	private static final class ProcessingSample {
		private final long startedAtNanos;
		private long relayFanoutNanos;

		private ProcessingSample(long startedAtNanos) {
			this.startedAtNanos = startedAtNanos;
		}
	}

	private static final class SampleWindow {
		private final AtomicLong totalSamples = new AtomicLong();
		private final AtomicLongArray sequenceNumbers = new AtomicLongArray(SAMPLE_CAPACITY);
		private final AtomicLongArray durationsNanos = new AtomicLongArray(SAMPLE_CAPACITY);

		private void record(long durationNanos) {
			long sequence = totalSamples.incrementAndGet();
			int slot = (int) ((sequence - 1) % SAMPLE_CAPACITY);
			durationsNanos.set(slot, durationNanos);
			sequenceNumbers.set(slot, sequence);
		}

		private MetricSnapshot snapshot() {
			long total = totalSamples.get();
			int expectedSamples = (int) Math.min(total, SAMPLE_CAPACITY);
			long firstSequence = total - expectedSamples + 1;
			long[] durations = new long[expectedSamples];
			int sampleCount = 0;
			for (long sequence = firstSequence; sequence <= total; sequence++) {
				int slot = (int) ((sequence - 1) % SAMPLE_CAPACITY);
				long beforeRead = sequenceNumbers.get(slot);
				long duration = durationsNanos.get(slot);
				long afterRead = sequenceNumbers.get(slot);
				if (beforeRead == sequence && afterRead == sequence) {
					durations[sampleCount++] = duration;
				}
			}
			Arrays.sort(durations, 0, sampleCount);
			return new MetricSnapshot(total, sampleCount,
					percentile(durations, sampleCount, 0.50),
					percentile(durations, sampleCount, 0.95),
					percentile(durations, sampleCount, 0.99));
		}

		private static long percentile(long[] sortedDurations, int sampleCount, double percentile) {
			if (sampleCount == 0) {
				return 0;
			}
			int index = Math.max(0, (int) Math.ceil(percentile * sampleCount) - 1);
			return sortedDurations[index];
		}
	}
}