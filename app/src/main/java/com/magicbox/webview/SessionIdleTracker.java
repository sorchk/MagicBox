package com.magicbox.webview;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SessionIdleTracker {
    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public void hide(String profileId, long now, long timeoutMinutes) {
        entries.put(profileId, new Entry(now, timeoutMinutes));
    }

    public void show(String profileId) {
        entries.remove(profileId);
    }

    public void remove(String profileId) {
        entries.remove(profileId);
    }

    public void updateTimeout(String profileId, long timeoutMinutes) {
        Entry entry = entries.get(profileId);
        if (entry != null) {
            entry.timeoutMinutes = timeoutMinutes;
        }
    }

    public List<String> expire(long now) {
        List<String> expired = new ArrayList<>();
        Iterator<Map.Entry<String, Entry>> iterator = entries.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<String, Entry> mapEntry = iterator.next();
            Entry entry = mapEntry.getValue();
            if (SessionTimeoutPolicy.isExpired(entry.hiddenAt, now, entry.timeoutMinutes)) {
                expired.add(mapEntry.getKey());
                iterator.remove();
            }
        }
        return expired;
    }

    public long nextDeadline(long now) {
        long next = Long.MAX_VALUE;
        for (Entry entry : entries.values()) {
            long deadline = SessionTimeoutPolicy.deadlineMillis(entry.hiddenAt, entry.timeoutMinutes);
            if (deadline < next) {
                next = deadline;
            }
        }
        return next;
    }

    public boolean isHidden(String profileId) {
        return entries.containsKey(profileId);
    }

    /** Returns when the session was hidden, or -1 when it is not tracked as idle. */
    public long hiddenAt(String profileId) {
        Entry entry = entries.get(profileId);
        return entry == null ? -1L : entry.hiddenAt;
    }

    /** Returns the idle timeout in minutes, or {@link SessionTimeoutPolicy#NEVER_MINUTES}. */
    public long timeoutMinutes(String profileId) {
        Entry entry = entries.get(profileId);
        return entry == null ? SessionTimeoutPolicy.NEVER_MINUTES : entry.timeoutMinutes;
    }

    private static final class Entry {
        private final long hiddenAt;
        private long timeoutMinutes;

        private Entry(long hiddenAt, long timeoutMinutes) {
            this.hiddenAt = hiddenAt;
            this.timeoutMinutes = timeoutMinutes;
        }
    }
}
