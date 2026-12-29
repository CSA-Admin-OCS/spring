package com.open.spring.mvc.directmessages;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Decides which typing signals go out, for direct messages and group chat alike. A person's start
 * goes out at most once per chat in the window, and a stop only after a start that went out. Each
 * kind of chat keeps its own instance, since a conversation and a group can have the same id.
 * In memory only.
 */
public final class TypingThrottle {

    private final long windowMillis;
    /** When each person's last start in each chat went out. */
    private final ConcurrentHashMap<Key, Long> lastStart = new ConcurrentHashMap<>();
    private Clock clock = Clock.systemUTC();

    public TypingThrottle(Duration window) {
        this.windowMillis = window.toMillis();
    }

    public void setClock(Clock clock) {
        this.clock = clock;
    }

    /** Whether this start should go out. */
    public boolean start(Long chatId, Long personId) {
        long now = clock.millis();
        boolean[] allowed = {false};
        lastStart.compute(new Key(chatId, personId), (key, last) -> {
            if (last == null || now - last >= windowMillis) {
                allowed[0] = true;
                return now;
            }
            return last;
        });
        if (allowed[0]) {
            prune(now);
        }
        return allowed[0];
    }

    /** Forgets the last start, so typing again shows at once. Whether there was one, so a stop should go out. */
    public boolean stop(Long chatId, Long personId) {
        return lastStart.remove(new Key(chatId, personId)) != null;
    }

    int trackedEntries() {
        return lastStart.size();
    }

    /** Keeps the map from growing forever: drops stale entries once it is large. */
    private void prune(long now) {
        if (lastStart.size() > DirectMessageLimits.TYPING_PRUNE_THRESHOLD) {
            lastStart.values().removeIf(last -> now - last > DirectMessageLimits.TYPING_ENTRY_MAX_AGE_MILLIS);
        }
    }

    private record Key(Long chatId, Long personId) {
    }
}
