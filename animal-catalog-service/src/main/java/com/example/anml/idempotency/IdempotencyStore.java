package com.example.anml.idempotency;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

public class IdempotencyStore {

    public enum State {
        STARTED,
        IN_PROGRESS,
        DONE
    }

    public record SavedResponse(int status, String contentType, byte[] body) {
    }

    public record Begin(State state, SavedResponse saved) {
    }

    private static final SavedResponse IN_PROGRESS_MARKER = new SavedResponse(-1, null, new byte[0]);

    private final ConcurrentMap<String, SavedResponse> entries = new ConcurrentHashMap<>();

    public Begin begin(String key) {
        SavedResponse previous = entries.putIfAbsent(key, IN_PROGRESS_MARKER);
        if (previous == null) {
            return new Begin(State.STARTED, null);
        }
        if (previous == IN_PROGRESS_MARKER) {
            return new Begin(State.IN_PROGRESS, null);
        }
        return new Begin(State.DONE, previous);
    }

    public void complete(String key, SavedResponse response) {
        entries.put(key, response);
    }

    public void remove(String key) {
        entries.remove(key);
    }

    public void clear() {
        entries.clear();
    }
}
