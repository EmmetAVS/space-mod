package assy01;

import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** A craft between assembly and disassembly. Its contents never change; where it is and how it lies do. */
public final class HeldCraft {
    public final int id;
    public final Contents contents;
    public ResourceKey<Level> dimension;
    /** The centre of the box around its blocks. */
    public final Vector3d center = new Vector3d();
    public final Quaterniond attitude = new Quaterniond();
    /** True while the assembly's record is not closed because its chunks could not be written. */
    boolean open;
    CraftEntity entity;
    boolean moved;
    private final List<List<AABB>> shapes;
    private CraftLook look;
    private Solid solid;

    HeldCraft(int id, Contents contents, List<List<AABB>> shapes) {
        this.id = id;
        this.contents = contents;
        this.shapes = shapes;
        this.dimension = contents.dimension();
        Fit.middle(contents).add(contents.origin().getX(), contents.origin().getY(), contents.origin().getZ(), center);
    }

    /** What clients are sent, and what the craft is solid with: made once, since the contents never change. */
    public CraftLook look() {
        if (look == null) {
            look = CraftLook.of(contents, shapes);
        }
        return look;
    }

    public Solid solid() {
        if (solid == null) {
            solid = new Solid(look());
        }
        return solid;
    }

    /** Where it is, as collision and clients take it. */
    public Vec3 place() {
        return new Vec3(center.x, center.y, center.z);
    }

    /** How it lies, at the precision clients are sent, which the server collides with as well. */
    public Quaternionf facing() {
        return new Quaternionf(attitude);
    }

    public static String name(int id) {
        return "craft" + id;
    }

    CompoundTag pose(CompoundTag into) {
        into.putString("dimension", dimension.location().toString());
        into.putDouble("x", center.x);
        into.putDouble("y", center.y);
        into.putDouble("z", center.z);
        into.putDouble("qx", attitude.x);
        into.putDouble("qy", attitude.y);
        into.putDouble("qz", attitude.z);
        into.putDouble("qw", attitude.w);
        return into;
    }

    void readPose(CompoundTag from) {
        dimension = ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(from.getString("dimension")));
        center.set(from.getDouble("x"), from.getDouble("y"), from.getDouble("z"));
        attitude.set(from.getDouble("qx"), from.getDouble("qy"), from.getDouble("qz"), from.getDouble("qw"));
    }
}
