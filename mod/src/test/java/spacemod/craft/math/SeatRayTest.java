package spacemod.craft.math;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;
import org.junit.jupiter.api.Test;
import spacemod.craft.CraftDesign;

class SeatRayTest {
    private static final CraftPose LEVEL = new CraftPose(CraftDesign.CENTRE, Quat.IDENTITY);
    private static final CraftPose TURNED = new CraftPose(new Vec(500, 90, -200),
            Quat.ofYaw(115).mul(Quat.about(new Vec(1, 0, 0), 0.6)).mul(Quat.about(new Vec(0, 0, 1), 2.4)));

    private static Vec middle(int seat) {
        return CraftDesign.SEATS.get(seat).add(new Vec(0.5, 0.5, 0.5));
    }

    private static Optional<SeatRay.Hit> aim(CraftPose pose, Vec fromLocal, Vec atLocal) {
        Vec from = pose.toWorld(fromLocal);
        return SeatRay.nearest(from, pose.toWorld(atLocal).sub(from), 4.5, pose, seat -> true);
    }

    @Test
    void hitsFromInsideTheCabin() {
        SeatRay.Hit hit = aim(LEVEL, new Vec(3.5, 3, 10.5), middle(0)).orElseThrow();
        assertEquals(0, hit.seat());
        assertEquals(1, hit.distance(), 1e-9);
    }

    @Test
    void missesWhenLookingAway() {
        assertTrue(aim(LEVEL, new Vec(3.5, 3, 10.5), new Vec(3.5, 4, 10.5)).isEmpty());
    }

    @Test
    void missesBeyondReach() {
        assertTrue(aim(LEVEL, new Vec(3.5, 7, 10.5), middle(0)).isEmpty());
    }

    @Test
    void hitsEverySeatOfAYawedAndRolledCraft() {
        for (int seat = 0; seat < 4; seat++) {
            Vec above = middle(seat).add(new Vec(0, 2, 0));
            assertEquals(seat, aim(TURNED, above, middle(seat)).orElseThrow().seat());
        }
    }

    @Test
    void theNearerOfTwoSeatsOnOneRayWins() {
        Vec behind = new Vec(3.5, 1.5, 3.2);
        // Seat 3 (z 4) and seat 0 (z 10) both lie on this line.
        assertEquals(3, aim(TURNED, behind, middle(0)).orElseThrow().seat());
    }

    @Test
    void seatsNotConsideredAreSeenThrough() {
        Vec from = new Vec(3.5, 1.5, 7.5);
        CraftPose pose = LEVEL;
        SeatRay.Hit hit = SeatRay.nearest(pose.toWorld(from), new Vec(0, 0, 1), 4.5, pose, seat -> seat != 3)
                .orElseThrow();
        assertEquals(0, hit.seat());
    }

    /** A seated player's yaw and pitch are relative to the craft, so the ray must be turned. */
    @Test
    void aSeatedLookSelectsBySeatOnlyOnceTurnedIntoTheWorld() {
        Vec eye = CraftDesign.eye(0);
        Vec target = middle(1).add(new Vec(0, 0.3, 0));
        Vec local = target.sub(eye);
        double yaw = Math.toDegrees(Math.atan2(-local.x(), local.z()));
        double pitch = Math.toDegrees(Math.atan2(-local.y(), Math.hypot(local.x(), local.z())));
        Vec relative = Vec.look(yaw, pitch);
        Vec from = TURNED.toWorld(eye);
        assertEquals(1, SeatRay.nearest(from, TURNED.rotation().apply(relative), 4.5, TURNED, s -> true)
                .orElseThrow().seat());
        Optional<SeatRay.Hit> raw = SeatRay.nearest(from, relative, 4.5, TURNED, s -> true);
        assertTrue(raw.isEmpty() || raw.get().seat() != 1);
    }
}
