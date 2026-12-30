package com.selfequalsthis.regionapi;

import java.util.Collection;
import java.util.Optional;

import org.spongepowered.api.ResourceKey;
import org.spongepowered.math.vector.Vector3d;

public interface RegionProvider {

    ResourceKey id();

    Collection<Region> regions(ResourceKey worldKey);

    Optional<Region> region(ResourceKey key);

    Collection<Region> regionsAt(ResourceKey worldKey, Vector3d position);
}
