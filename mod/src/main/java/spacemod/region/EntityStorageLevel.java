package spacemod.region;

import net.minecraft.server.level.ServerLevel;

/** On every {@code EntityStorage}: which level's entities it stores. */
public interface EntityStorageLevel {
    ServerLevel spacemod$level();
}
