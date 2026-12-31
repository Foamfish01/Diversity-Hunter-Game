package dhg;

import java.util.Map;
import java.util.UUID;

/** The base mod never links Simple Voice Chat classes when the optional mod is absent. */
public abstract class TeamVoice {
    public static volatile TeamVoice active;
    public abstract boolean groupsEnabled();
    public abstract void sync(Map<UUID, Match.Team> channels);
}
