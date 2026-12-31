package dhg;

import java.util.*;

/** One independent clock for each continuous crouch in the current round. */
final class CrouchTimer {
    private static final int INTERVAL = 30 * 20, DURATION = 3 * 20;
    private final Map<UUID, Long> starts = new HashMap<>();
    private final Set<UUID> broadcasting = new HashSet<>();

    // Return true on either edge, including standing up during a broadcast.
    boolean sample(UUID id, boolean crouching, long tick) {
        if (!crouching) return forget(id);
        Long start = starts.get(id);
        if (start == null) {
            starts.put(id, tick);
            return false;
        }
        long elapsed = tick - start;
        return elapsed >= INTERVAL && elapsed % INTERVAL < DURATION
            ? broadcasting.add(id) : broadcasting.remove(id);
    }
    boolean revealed(UUID id) { return broadcasting.contains(id); }
    boolean forget(UUID id) {
        starts.remove(id);
        return broadcasting.remove(id);
    }
    void clear() {
        starts.clear();
        broadcasting.clear();
    }
}
