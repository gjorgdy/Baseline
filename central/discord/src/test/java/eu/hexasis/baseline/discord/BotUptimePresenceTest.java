package eu.hexasis.baseline.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.managers.Presence;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.time.Duration;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class BotUptimePresenceTest {
	@Test
	@Tag("TestID=VCS-UT-UPT-001")
	void formatsUptimeUsingReadableElapsedUnits() {
		assertEquals("online for less than a minute", BotUptimePresence.activityText(Duration.ZERO));
		assertEquals("online for 1 minute", BotUptimePresence.activityText(Duration.ofMinutes(1)));
		assertEquals("online for 2 hours", BotUptimePresence.activityText(Duration.ofHours(2)));
		assertEquals("online for 22 days", BotUptimePresence.activityText(Duration.ofDays(22)));
	}

	@Test
	@Tag("TestID=VCS-UT-UPT-002")
	void refreshesBotActivityAsUptimeIncreases() throws InterruptedException {
		Configuration configuration = new Configuration(false, null, null, Set.of(), null, null);
		Warnings warnings = new Warnings(configuration);
		AtomicLong nanoTime = new AtomicLong();
		AtomicReference<Activity> activity = new AtomicReference<>();
		CountDownLatch activityUpdated = new CountDownLatch(2);
		Presence presence = proxy(Presence.class, (proxy, method, arguments) -> {
			if (method.getName().equals("setActivity")) {
				activity.set((Activity) arguments[0]);
				activityUpdated.countDown();
			}
			return null;
		});
		JDA jda = proxy(JDA.class, (proxy, method, arguments) -> method.getName().equals("getPresence")
				? presence : null);

		try (BotUptimePresence uptimePresence = new BotUptimePresence(
				jda, warnings, nanoTime::get, Duration.ofMillis(10))) {
			uptimePresence.start();
			assertEquals("online for less than a minute", activity.get().getName());

			nanoTime.set(Duration.ofDays(22).toNanos());
			assertTrue(activityUpdated.await(1, TimeUnit.SECONDS));
			assertEquals("online for 22 days", activity.get().getName());
		}
	}

	private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler));
	}
}