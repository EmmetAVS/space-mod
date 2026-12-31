package broken;

import java.util.List;
import session.Session;
import session.Stage;
import session.Step;

/** For test_game.py: each step fails in its own way. */
public final class Broken extends Session {
    @Override
    public List<Step> steps() {
        return List.of(new Step("A check fails", 1, "") {
            @Override
            protected void end(Stage s) {
                s.check("one is two", false, "it is one");
            }
        }, new Step("The step throws", 1, "") {
            @Override
            protected void tick(Stage s, int t) {
                if (t == 5) {
                    s.command("give PlayerA tinymod:nothing");
                }
            }
        }, new Step("The server dies", 1, "") {
            @Override
            protected void tick(Stage s, int t) {
                if (t == 5) {
                    Runtime.getRuntime().halt(9);
                }
            }
        }, new Step("A step after them", 1, "") {});
    }
}
