import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.lang.reflect.Method;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import spacemod.bodies.BodyCatalog;
import spacemod.coast.CoastingOrbit;
import spacemod.coast.Placement;
import spacemod.craft.FlightTelemetry;
import spacemod.craft.OrbitTag;
import spacemod.craft.math.Vec;
import spacemod.frames.AstroState;

/** Bytes of the ORBIT entity data a burning craft sends each tick. Needs the game's classes. */
public final class SyncSize {
    public static void main(String[] args) throws Exception {
        BodyCatalog catalog = new BodyCatalog();
        CompoundTag tag = OrbitTag.encode(new CoastingOrbit(new AstroState(BodyCatalog.EARTH, 0,
                Placement.circular(catalog.body(BodyCatalog.EARTH), 400_000, 0)), catalog));
        Method write = FlightTelemetry.class.getDeclaredMethod("writeTo", CompoundTag.class);
        write.setAccessible(true);
        write.invoke(new FlightTelemetry(200, 1, true, true, Vec.ZERO), tag);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeAnyTag(tag, new DataOutputStream(bytes));
        System.out.println("ORBIT tag: " + bytes.size() + " bytes; at 20 ticks a second "
                + bytes.size() * 20 + " bytes a second for each watching client");
    }
}
