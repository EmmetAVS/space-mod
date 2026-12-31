package session;

import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** What a step can see and do. Everything is called on the server's thread. */
public final class Stage {
    private final Runner runner;

    Stage(Runner runner) {
        this.runner = runner;
    }

    Runner runner() {
        return runner;
    }

    // What there is.

    public MinecraftServer server() {
        return runner.server;
    }

    /** By its ID, such as {@code minecraft:overworld}. */
    public ServerLevel level(String id) {
        ServerLevel level = runner.server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(id)));
        if (level == null) {
            throw new IllegalArgumentException("there is no dimension " + id);
        }
        return level;
    }

    /** The names in {@code session.json}, in its order. */
    public List<String> players() {
        return runner.players;
    }

    public ServerPlayer player(String name) {
        ServerPlayer player = runner.server.getPlayerList().getPlayerByName(name);
        if (player == null) {
            throw new IllegalArgumentException("there is no player " + name + (runner.players.contains(name)
                    ? " in the game now" : "; the session has " + runner.players));
        }
        return player;
    }

    /** Whether the server plays this player itself. */
    public boolean simulated(String player) {
        return runner.isSimulated(player);
    }

    /** Whether the run is headless or unattended. */
    public boolean nobodyThere() {
        return runner.nobody;
    }

    public boolean headless() {
        return runner.headless;
    }

    /** Seconds on the run's timeline. */
    public double now() {
        return Out.now();
    }

    // Doing things.

    /** Runs a command as the server's console and returns what it says. Throws if it is refused or fails. */
    public String command(String line) {
        return runner.command(line, true);
    }

    /** The same for a command that may fail, such as killing items when there are none. */
    public String tryCommand(String line) {
        return runner.command(line, false);
    }

    /** What a person would do. */
    public Hands hands(String player) {
        return runner.hands(player);
    }

    /** Puts a player somewhere, flying as in creative mode. */
    public void put(String player, String level, Vec3 at, float yaw) {
        ServerPlayer who = player(player);
        who.stopRiding();
        command("execute in " + level + " run tp " + player + " " + at.x + " " + at.y + " " + at.z + " " + yaw + " 0");
        who = player(player);
        who.getAbilities().flying = who.getAbilities().mayfly;
        who.onUpdateAbilities();
    }

    /** Stops the world's time or lets it go. The step's own ticks go on. */
    public void freeze(boolean on) {
        runner.freeze(on);
    }

    /** Lets the next ticks pass as fast as the server can. */
    public void fast(int ticks) {
        runner.fast(ticks);
    }

    /** Delay of every client's connection, each way, until the step ends. */
    public void delay(int ms, int jitter) {
        runner.delay(ms, jitter);
    }

    /** View distance of the server and render distance of the clients, in chunks, until the step ends. */
    public void view(int server, int render, boolean uncapped) {
        runner.view(server, render, uncapped);
    }

    public void view(int distance, boolean uncapped) {
        view(distance, distance, uncapped);
    }

    /** Disconnects a player, who comes back by themselves after about so many ticks. */
    public void leave(String player, int ticks) {
        runner.leave(player, ticks);
    }

    // Showing things.

    /** Text shown below what to watch, until the next. {@code {sneak}} becomes the key that is bound to it. */
    public void text(String now) {
        runner.text = now;
    }

    /** Points a player to something with an arrow, its distance and, at a place, sparks. Null ends it. */
    public void point(String player, Target at) {
        runner.aim(player, at, true);
    }

    /** Turns a player's view to something and keeps it there. Null ends it. */
    public void follow(String player, Target at) {
        runner.aim(player, at, false);
    }

    // Recording things.

    /** Records whether something is so. The run fails if one check does. */
    public void check(String what, boolean fine, String detail) {
        runner.check(what, fine ? "ok" : "FAILED", detail);
    }

    /** Records that something could not be tried here, for example by a simulated player. It is no failure. */
    public void notDone(String what, String why) {
        runner.check(what, "not done", why);
    }

    /** An event of the session's own. */
    public void event(String kind, String detail) {
        Out.event(kind, "text", detail);
    }

    /** Gives a thing a name that says more: the summary shows it beside {@code thing}. */
    public void label(String thing, String label) {
        Out.event("name", "thing", thing, "label", label);
    }

    public void mark(String why) {
        runner.mark("session", why, Out.now());
    }

    /** A picture of every window as it is. */
    public void picture(String label) {
        runner.pictures(label, List.of());
    }

    /** Pictures without the panel, one after another from these places and in these directions. */
    public void pictures(String label, List<View> views) {
        runner.pictures(label, views);
    }

    public Count count(String level, BoundingBox box) {
        return Count.of(level(level), box);
    }

    // The course of the session.

    /** Ends the step at the end of this tick, with its checks. */
    public void finish() {
        runner.finishing = true;
    }

    /** Keeps a value for later steps, also over a restart. */
    public void keep(String key, String value) {
        runner.kept.put(key, value);
    }

    /** A value that an earlier step kept. */
    public String kept(String key) {
        String value = runner.kept.get(key);
        if (value == null) {
            throw new IllegalStateException("no step has kept " + key);
        }
        return value;
    }

    /** Ends the step with its checks, and the server with it; the next step goes on after it on the same world. */
    public void restart(Restart how) {
        restart(how, Map.of());
    }

    /** The same, with system properties for the server's next start only. */
    public void restart(Restart how, Map<String, String> properties) {
        runner.restart(how, properties);
    }

    /**
     * Says that the product itself will now end the server during this step, for example because a property asks it
     * to at a certain point. The next step goes on after it. If the step ends first, that is a failed check.
     */
    public void expectDeath() {
        runner.expectDeath();
    }
}
