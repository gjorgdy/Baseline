package eu.hexasis.baseline.client.chat;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class ChatSessionLruCache<K, V> {
	private final int maximumEntries;
	private final LinkedHashMap<K, V> entries = new LinkedHashMap<>(16, 0.75f, true);

	ChatSessionLruCache(int maximumEntries) {
		if (maximumEntries < 1) {
			throw new IllegalArgumentException("Maximum cache entries must be positive.");
		}
		this.maximumEntries = maximumEntries;
	}

	V get(K key) {
		return entries.get(key);
	}

	boolean containsKey(K key) {
		return entries.containsKey(key);
	}

	V remove(K key) {
		return entries.remove(key);
	}

	int size() {
		return entries.size();
	}

	List<V> put(K key, V value) {
		entries.put(key, value);
		List<V> evicted = new ArrayList<>();
		while (entries.size() > maximumEntries) {
			Iterator<Map.Entry<K, V>> iterator = entries.entrySet().iterator();
			evicted.add(iterator.next().getValue());
			iterator.remove();
		}
		return List.copyOf(evicted);
	}

	V removeLeastRecentlyUsed() {
		if (entries.isEmpty()) {
			return null;
		}
		Iterator<Map.Entry<K, V>> iterator = entries.entrySet().iterator();
		V removed = iterator.next().getValue();
		iterator.remove();
		return removed;
	}
}