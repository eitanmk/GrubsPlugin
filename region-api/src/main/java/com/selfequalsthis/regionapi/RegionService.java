package com.selfequalsthis.regionapi;

import java.util.Collection;
import java.util.Optional;

import org.spongepowered.api.ResourceKey;
import org.spongepowered.math.vector.Vector3d;


public interface RegionService {

    void registerProvider(RegionProvider provider);

    boolean unregisterProvider(ResourceKey providerId);

    Collection<RegionProvider> providers();

    Optional<Region> region(ResourceKey key);

    Collection<Region> regionsAt(ResourceKey worldKey, Vector3d position);

    Collection<Region> regionsAt(ResourceKey worldKey, Vector3d position, ResourceKey providerId);
}
