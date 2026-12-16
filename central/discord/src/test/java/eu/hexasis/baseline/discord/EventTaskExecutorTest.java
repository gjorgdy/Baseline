package eu.hexasis.baseline.discord;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.sql.SQLException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class EventTaskExecutorTest {
	@Test
	@Tag("TestID:VCS-UT-EVT-001")
	void retriesDatabaseFailuresUntilTheTaskSucceeds() throws Exception {
		AtomicInteger attempts = new AtomicInteger();
		CountDownLatch completed = new CountDownLatch(1);
		try (EventTaskExecutor executor = new EventTaskExecutor(new Warnings(null))) {
			executor.execute("test database task", () -> {
				if (attempts.incrementAndGet() < 3) {
					throw new SQLException("temporary failure");
				}
				completed.countDown();
			});

			assertTrue(completed.await(3, TimeUnit.SECONDS));
		}
		assertEquals(3, attempts.get());
	}

	@Test
	@Tag("TestID:VCS-UT-EVT-002")
	void reportsTerminalTaskFailuresToTheFailureHandler() throws Exception {
		CountDownLatch failed = new CountDownLatch(1);
		AtomicReference<Throwable> reportedFailure = new AtomicReference<>();
		try (EventTaskExecutor executor = new EventTaskExecutor(new Warnings(null))) {
			executor.execute("test failing task", () -> {
				throw new IllegalStateException("permanent failure");
			}, failure -> {
				reportedFailure.set(failure);
				failed.countDown();
			});

			assertTrue(failed.await(2, TimeUnit.SECONDS));
		}
		assertInstanceOf(IllegalStateException.class, reportedFailure.get());
		assertEquals("permanent failure", reportedFailure.get().getMessage());
	}

	@Test
	@Tag("TestID:VCS-UT-EVT-003")
	void drainsQueuedTasksBeforeClosing() throws Exception {
		EventTaskExecutor executor = new EventTaskExecutor(new Warnings(null));
		CountDownLatch workersStarted = new CountDownLatch(2);
		CountDownLatch releaseWorkers = new CountDownLatch(1);
		CountDownLatch queuedTaskCompleted = new CountDownLatch(1);
		for (int index = 0; index < 2; index++) {
			executor.execute("blocking database task", () -> {
				workersStarted.countDown();
				releaseWorkers.await();
			});
		}
		assertTrue(workersStarted.await(2, TimeUnit.SECONDS));
		executor.execute("queued database task", queuedTaskCompleted::countDown);
		Thread shutdown = new Thread(executor::close);
		shutdown.start();
		releaseWorkers.countDown();

		assertTrue(queuedTaskCompleted.await(2, TimeUnit.SECONDS));
		shutdown.join(2_000);
		assertFalse(shutdown.isAlive());
	}
}