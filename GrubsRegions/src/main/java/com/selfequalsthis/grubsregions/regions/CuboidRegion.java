package com.selfequalsthis.grubsregions.regions;

import java.util.Optional;

import com.selfequalsthis.regionapi.Region;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.util.AABB;
import org.spongepowered.math.vector.Vector3d;

public record CuboidRegion(ResourceKey key, ResourceKey worldKey, AABB box) implements Region {

    @Override
    public Optional<AABB> boundingBox() {
        return Optional.of(this.box);
    }

    @Override
    public boolean contains(final Vector3d position) {
        return this.box.contains(position);
    }
}
