package rend05.view;

import java.util.ArrayList;
import java.util.List;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;

/**
 * A floating viewer's region frame on the client. A merge, split or recentring moves the player and
 * changes the frame, in separate messages that two frames of the picture can fall between. So a new
 * frame carries where the player was moved to, and is used only once the player is there.
 */
public final class FrameGate {
    /**
     * @param anchor the native point that stands for the origin, or null if the player is in no region
     * @param origin the orbit the region's origin follows
     * @param movedTo where the server has the player in this frame
     * @param shift how far the change of frame moved the player; zero if it did not
     * @param sequence the server's number for this frame, for the recording
     */
    public record Frame(int sequence, Vec anchor, AstroState origin, Vec movedTo, Vec shift) {}

    private Frame current;
    private final List<Frame> pending = new ArrayList<>();

    public void receive(Frame frame) {
        pending.add(frame);
    }

    /** The frame to use for a player now at {@code player}. */
    public Frame at(Vec player) {
        for (int i = pending.size() - 1; i >= 0; i--) {
            Frame frame = pending.get(i);
            // Nearer where the player was moved to than where they would be without the move.
            if (player.sub(frame.movedTo()).length() <= player.sub(frame.movedTo().sub(frame.shift())).length()) {
                current = frame;
                pending.subList(0, i + 1).clear();
                break;
            }
        }
        return current;
    }

    public void clear() {
        current = null;
        pending.clear();
    }
}
