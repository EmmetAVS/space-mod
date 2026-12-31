package hold;

import java.util.List;
import session.Session;
import session.Stage;
import session.Step;
import tinymod.TinyMod;

public final class Hold extends Session {
    @Override
    public List<Step> steps() {
        return List.of(new Step("A player holds a pebble", 2, "There is a pebble in your hand.") {
            @Override
            protected void begin(Stage s) {
                s.command("item replace entity PlayerA weapon.mainhand with tinymod:pebble 3");
            }

            @Override
            protected void act(Stage s, int t) {
                if (t == 10) {
                    s.hands("PlayerA").drop(false);
                }
            }

            @Override
            protected void end(Stage s) {
                int count = s.player("PlayerA").getInventory().countItem(TinyMod.PEBBLE.get());
                s.check("one of three was dropped", count == 2, count + " left");
            }
        });
    }
}
