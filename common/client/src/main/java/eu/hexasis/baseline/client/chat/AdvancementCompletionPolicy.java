package eu.hexasis.baseline.client.chat;

public final class AdvancementCompletionPolicy {
	private AdvancementCompletionPolicy() {
	}

	public static boolean shouldPublishNewlyCompletedEvent(
			boolean awardSucceeded, boolean wasCompleteBeforeAward, boolean isCompleteAfterAward) {
		return awardSucceeded && !wasCompleteBeforeAward && isCompleteAfterAward;
	}
}