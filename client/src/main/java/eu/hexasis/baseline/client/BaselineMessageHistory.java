package eu.hexasis.baseline.client;

import eu.hexasis.baseline.protocol.BaselineChatMessage;
import eu.hexasis.baseline.protocol.BaselineEvent;
import eu.hexasis.baseline.protocol.BaselineProtocol;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

public final class BaselineMessageHistory {
	public static final int MAX_MESSAGES = 50;

	private final Deque<String> frames = new ArrayDeque<>(MAX_MESSAGES);

	public synchronized void add(BaselineChatMessage message) {
		addFrame(BaselineProtocol.encodeChat(Objects.requireNonNull(message)));
	}

	public synchronized void add(BaselineEvent event) {
		addFrame(BaselineProtocol.encodeEvent(Objects.requireNonNull(event)));
	}

	public synchronized List<BaselineProtocol.Frame> snapshot() {
		ArrayList<BaselineProtocol.Frame> snapshot = new ArrayList<>(frames.size());
		for (String frame : frames) {
			snapshot.add(BaselineProtocol.parseFrame(frame));
		}
		return List.copyOf(snapshot);
	}

	public synchronized void clear() {
		frames.clear();
	}

	private void addFrame(String frame) {
		if (frames.size() == MAX_MESSAGES) {
			frames.removeFirst();
		}
		frames.addLast(frame);
	}
}