package eu.hexasis.baseline.client.chat;

import java.util.concurrent.ThreadFactory;

final class ChatImageDownloadThreadFactory implements ThreadFactory {
	private int threadNumber;

	@Override
	public synchronized Thread newThread(Runnable task) {
		Thread thread = new Thread(task, "Baseline chat image " + ++threadNumber);
		thread.setDaemon(true);
		return thread;
	}
}
