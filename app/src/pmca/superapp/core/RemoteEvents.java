package pmca.superapp.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The remote API's event log (GET /api/events, docs/specs/remote-api.md): a bounded ring of
 * {seq, type, ...} objects with seq counting up from 1 for as long as the app runs. The camera side adds
 * events (a key changed, a picture was taken, the roll moved, a warning); clients read them by long-poll.
 * Thread-safe: the HTTP server waits in {@link #await} on its own thread while the camera thread adds.
 * The clock is injected, so tests run in virtual time. Plain JVM, unit-tested.
 */
public final class RemoteEvents {
    public static final String PROP = "prop", SHOT = "shot", CONTENTS_CHANGED = "contents_changed", ROLL = "roll", WARN = "warn";
    public static final int CAPACITY = 256;

    /** Time and waiting, so a test can run a long-poll without sleeping. */
    public interface Clock {
        long now();

        /** Waits on {@code lock} (held by the caller) for at most {@code ms}, or until notified. */
        void park(Object lock, long ms) throws InterruptedException;
    }

    /** Object.wait and System.currentTimeMillis. */
    public static final Clock SYSTEM = new Clock() {
        public long now() { return System.currentTimeMillis(); }

        public void park(Object lock, long ms) throws InterruptedException { lock.wait(ms); }
    };

    /** One read: the events after the asked seq, the cursor to ask from next, and whether the client fell behind. */
    public static final class Page {
        public final List<Map<String, Object>> events;
        public final long cursor;
        public final boolean reset;

        Page(List<Map<String, Object>> events, long cursor, boolean reset) {
            this.events = events; this.cursor = cursor; this.reset = reset;
        }
    }

    private final int capacity;
    private final Map<String, Object>[] ring;
    private long last; // seq of the newest event, 0 = none yet

    public RemoteEvents() { this(CAPACITY); }

    @SuppressWarnings("unchecked")
    public RemoteEvents(int capacity) {
        this.capacity = Math.max(1, capacity);
        this.ring = new Map[this.capacity];
    }

    /** Adds an event: type plus fields in the given order (key, value, key, value, ...). Returns its seq. */
    public synchronized long add(String type, Object... fields) {
        Map<String, Object> e = new LinkedHashMap<String, Object>();
        e.put("seq", last + 1);
        e.put("type", type);
        for (int i = 0; i + 1 < fields.length; i += 2) e.put(String.valueOf(fields[i]), fields[i + 1]);
        last++;
        ring[(int) ((last - 1) % capacity)] = e;
        notifyAll();
        return last;
    }

    public synchronized long last() { return last; }

    /** Oldest seq still held (last + 1 when empty). */
    public synchronized long oldest() { return Math.max(1, last - capacity + 1); }

    /**
     * The events after {@code since}, oldest first. since &lt; 0 means "from now on" (no events, cursor = last).
     * reset = true when the client missed events: the ring no longer holds since + 1, or since is ahead of the
     * camera (the app restarted). Then events are what the ring still holds (none for a client ahead).
     */
    public synchronized Page since(long since) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        if (since < 0) return new Page(out, last, false);
        if (since > last) return new Page(out, last, true);
        long from = since + 1;
        boolean reset = from < oldest();
        if (reset) from = oldest();
        for (long s = from; s <= last; s++) out.add(ring[(int) ((s - 1) % capacity)]);
        return new Page(out, last, reset);
    }

    /**
     * Like {@link #since}, but waits up to {@code waitMs} for an event when there is none yet (long-poll).
     * since &lt; 0 waits for the first event after now.
     */
    public synchronized Page await(long since, long waitMs, Clock clock) {
        long after = since < 0 ? last : since;
        long deadline = clock.now() + Math.max(0, waitMs);
        while (last == after) {
            long left = deadline - clock.now();
            if (left <= 0) break;
            try {
                clock.park(this, left);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return since(after);
    }
}
