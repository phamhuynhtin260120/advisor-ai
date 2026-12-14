package vn.advisorai.app.chat;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Gioi han so lan goi trong mot khoang thoi gian, luu trong bo nho (du cho 1 may chu). */
public class RateLimiter {

	private record Window(long startMillis, int count) {
	}

	private final int limit;
	private final long windowMillis;
	private final Map<String, Window> windows = new ConcurrentHashMap<>();

	public RateLimiter(int limit, Duration window) {
		this.limit = limit;
		this.windowMillis = window.toMillis();
	}

	/** true neu con luot; false neu da vuot gioi han. */
	public boolean tryAcquire(String key) {
		long now = System.currentTimeMillis();
		if (windows.size() > 10_000) {
			windows.values().removeIf(w -> now - w.startMillis() >= windowMillis);
		}
		Window w = windows.compute(key, (k, old) -> {
			if (old == null || now - old.startMillis() >= windowMillis) {
				return new Window(now, 1);
			}
			return new Window(old.startMillis(), old.count() + 1);
		});
		return w.count() <= limit;
	}
}
