package rend05.view;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import spacemod.bodies.BodyCatalog;
import spacemod.craft.math.CraftPose;
import spacemod.craft.math.Quat;
import spacemod.craft.math.Vec;

/** Everything one frame draws of craft, worked out before anything is drawn. */
public final class FramePlan {
    /**
     * @param centre where the craft's centre is, native, at its true distance
     * @param scale by which its camera-relative drawing is shrunk to stay inside the far plane
     * @param hullShare 1 a hull alone, 0 a point alone
     * @param hidden behind a body: not drawn
     * @param engine what a state drawing's exhaust is drawn from; null for an entity
     */
    public record Drawn(UUID id, Chooser.Source source, Vec centre, Quat rotation, double distance, double scale,
            double hullShare, boolean hidden, CraftHistory.Shown engine) {}

    /**
     * @param entities the pose of each craft entity the client has, at this frame
     * @param frame the viewer's place, or null if it is not known: then only entities can be drawn
     */
    public static List<Drawn> plan(List<Chooser.Item> items, Map<UUID, CraftPose> entities, ViewFrame frame,
            Vec camera, double farPlane, double pixelsPerRadian, BodyCatalog bodies) {
        List<Drawn> out = new ArrayList<>();
        for (Chooser.Item item : items) {
            if (item.source() == Chooser.Source.ENTITY) {
                CraftPose pose = entities.get(item.id());
                if (pose != null) {
                    out.add(new Drawn(item.id(), item.source(), pose.position(), pose.rotation(),
                            pose.position().sub(camera).length(), 1, 1, false, null));
                }
                continue;
            }
            if (frame == null || !item.shown().state().body().equals(frame.state().body())) {
                continue;
            }
            Vec centre = Placement.nativePosition(frame, item.shown().state());
            double distance = centre.sub(camera).length();
            out.add(new Drawn(item.id(), item.source(), centre, item.shown().rotation(), distance,
                    Placement.depthScale(distance, farPlane), Placement.hullShare(distance, pixelsPerRadian),
                    Placement.hidden(bodies, frame.state(), item.shown().state()), item.shown()));
        }
        return out;
    }

    private FramePlan() {}
}
