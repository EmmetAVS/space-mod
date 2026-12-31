package session;

import net.neoforged.fml.common.Mod;

/** The tool inside the game. Without {@code -Dsession.out} it does nothing. */
@Mod(SessionMod.ID)
public final class SessionMod {
    public static final String ID = "session";

    public SessionMod() {
        if (Out.on()) {
            Out.start();
            LogEvents.install();
        }
    }
}
