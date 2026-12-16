package eu.hexasis.baseline.central;

import org.openjdk.jmh.annotations.Benchmark;
import org.openjdk.jmh.annotations.BenchmarkMode;
import org.openjdk.jmh.annotations.Level;
import org.openjdk.jmh.annotations.Mode;
import org.openjdk.jmh.annotations.OutputTimeUnit;
import org.openjdk.jmh.annotations.Param;
import org.openjdk.jmh.annotations.Scope;
import org.openjdk.jmh.annotations.Setup;
import org.openjdk.jmh.annotations.State;
import org.openjdk.jmh.annotations.Threads;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@State(Scope.Benchmark)
@BenchmarkMode(Mode.Throughput)
@OutputTimeUnit(TimeUnit.SECONDS)
@Threads(4)
public class RelayTrafficBenchmark {
	@Param({"64", "1024"})
	private int messageLength;
	private RelayTrafficMonitor monitor;
	private String frameJson;
	private AtomicLong observedEvents;

	@Setup(Level.Trial)
	public void prepareInputs() {
		monitor = new RelayTrafficMonitor();
		observedEvents = new AtomicLong();
		monitor.addListener(event -> observedEvents.incrementAndGet());
		String message = "x".repeat(messageLength);
		frameJson = "{\"type\":\"CHAT\",\"data\":{\"server_id\":\"survival\","
				+ "\"user\":{\"nickname\":\"Alex\"},\"message\":\"" + message + "\"}}";
	}

	@Benchmark
	public void inspectAndPublishRelayFrame() {
		monitor.record("outbound", "Survival (survival)", frameJson);
	}
}