package dhg;

import static dhg.Match.Result.*;

public class RestartTimerTest {
    private static final RestartTimer timer = new RestartTimer();

    private static void waitTicks(boolean empty, int ticks) {
        for (int i = 0; i < ticks; i++)
            if (timer.tick(empty, 5)) throw new AssertionError("Unexpected restart at tick " + i);
    }

    public static void main(String[] args) {
        waitTicks(true, 120);
        timer.afterMatch(CANCELLED, true);
        waitTicks(true, 120);
        timer.afterMatch(HUNTERS, false);
        waitTicks(true, 120);
        for (var winner : new Match.Result[]{HUNTERS, RUNNERS}) {
            timer.afterMatch(winner, true);
            waitTicks(false, 72000);
            waitTicks(true, 99);
            waitTicks(false, 1);
            waitTicks(true, 99);
            if (!timer.tick(true, 5) || timer.pending()) throw new AssertionError("Expected a single restart");
            waitTicks(true, 120);
        }
        timer.afterMatch(RUNNERS, true);
        waitTicks(true, 99);
        timer.cancel();
        waitTicks(true, 120);
        System.out.println("Empty-server restart tests passed");
    }
}
