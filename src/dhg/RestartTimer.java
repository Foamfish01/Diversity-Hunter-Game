package dhg;

/** Only a completed round can arm the timer. Count consecutive empty server ticks. */
final class RestartTimer {
    private int emptyTicks = -1;

    boolean pending() { return emptyTicks >= 0; }

    void afterMatch(Match.Result outcome, boolean enabled) {
        emptyTicks = enabled && outcome != Match.Result.CANCELLED ? 0 : -1;
    }

    void cancel() { emptyTicks = -1; }

    boolean tick(boolean empty, int delaySeconds) {
        if (!pending()) return false;
        if (!empty) {
            emptyTicks = 0;
            return false;
        }
        if (++emptyTicks < delaySeconds * 20) return false;
        cancel();
        return true;
    }
}
