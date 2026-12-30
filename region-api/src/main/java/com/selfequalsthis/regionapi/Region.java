package com.selfequalsthis.regionapi;

import java.util.Optional;

import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.util.AABB;
import org.spongepowered.math.vector.Vector3d;
import org.spongepowered.math.vector.Vector3i;

public interface Region {

    ResourceKey key();

    ResourceKey worldKey();

    Optional<AABB> boundingBox();

    boolean contains(Vector3d position);

    default boolean contains(Vector3i blockPos) {
        return this.contains(blockPos.toDouble().add(0.5, 0.5, 0.5));
    }
}
