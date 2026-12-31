package rend06;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import session.Names;
import session.client.ClientSession;
import session.client.ClientValues;
import spacemod.craft.CraftEntity;
import spacemod.craft.math.Vec;

/**
 * Each craft that a frame draws, whether from its entity or from its state, in one channel: a craft that is lost or
 * shifted when one takes over from the other shows as missing or as a jump. {@code pixels} is the hull's length.
 *
 * <p>The list is REND-06's own and private to its package, so it is read by reflection. Once REND-06 is on main it can
 * be made public, and this be written without.
 */
public final class DrawnCraft implements ClientSession {
    private static Object call(String type, String method, Object... arguments) {
        try {
            for (Method found : Class.forName(type).getDeclaredMethods()) {
                if (found.getName().equals(method) && found.getParameterCount() == arguments.length) {
                    found.setAccessible(true);
                    return found.invoke(null, arguments);
                }
            }
            throw new NoSuchMethodError(type + "." + method);
        } catch (ClassNotFoundException e) {
            throw new NoClassDefFoundError(type); // a product without REND-06: the channel is then left out
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Object part(Object record, String name) {
        try {
            Method found = record.getClass().getMethod(name);
            found.setAccessible(true);
            return found.invoke(record);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @Override
    public void values(ClientValues v) {
        v.value("plan", 1, List.of("thing", "x blocks", "y blocks", "z blocks", "from", "source", "hidden", "pixels px"),
                (partial, row) -> {
            var viewer = ClientValues.viewpoint();
            Vec3 origin = ClientValues.drawn(viewer, partial);
            Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
            double scale = (Double) call("spacemod.client.craft.CraftDrawing", "pixelsPerRadian");
            for (Object drawn : (List<?>) call("spacemod.client.craft.ClientCraftViews", "plan")) {
                UUID id = (UUID) part(drawn, "id");
                Vec3 at;
                if (part(drawn, "centre") instanceof Vec centre) {
                    at = new Vec3(centre.x(), centre.y(), centre.z());
                } else if (call("spacemod.client.craft.ClientCraftViews", "entity", id) instanceof CraftEntity entity
                        && !entity.isRemoved()) {
                    at = ClientValues.drawn(entity, partial);
                } else {
                    continue; // nothing is drawn for it
                }
                row.write("craft-" + id.toString().substring(0, 8), at.x - origin.x, at.y - origin.y, at.z - origin.z,
                        Names.of(viewer), part(drawn, "source"), part(drawn, "hidden"),
                        call("spacemod.view.Placement", "hullPixels", at.distanceTo(eye), scale));
            }
        });
    }
}
