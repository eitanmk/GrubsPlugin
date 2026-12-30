package com.selfequalsthis.grubsregions;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import com.selfequalsthis.regionapi.Region;
import com.selfequalsthis.regionapi.RegionProvider;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.math.vector.Vector3d;

public final class GrubsRegionProvider implements RegionProvider {

    private final ResourceKey id;
    private final Map<ResourceKey, Region> regions = new ConcurrentHashMap<>();

    public GrubsRegionProvider(final ResourceKey id) {
        this.id = id;
    }

    public void addRegion(final Region region) {
        this.regions.put(region.key(), region);
    }

    public boolean removeRegion(final ResourceKey key) {
        return this.regions.remove(key) != null;
    }

    @Override
    public ResourceKey id() {
        return this.id;
    }

    @Override
    public Collection<Region> regions(final ResourceKey worldKey) {
        final List<Region> matches = new ArrayList<>();
        for (final Region region : this.regions.values()) {
            if (region.worldKey().equals(worldKey)) {
                matches.add(region);
            }
        }
        return Collections.unmodifiableList(matches);
    }

    @Override
    public Optional<Region> region(final ResourceKey key) {
        return Optional.ofNullable(this.regions.get(key));
    }

    @Override
    public Collection<Region> regionsAt(final ResourceKey worldKey, final Vector3d position) {
        final List<Region> matches = new ArrayList<>();
        for (final Region region : this.regions.values()) {
            if (region.worldKey().equals(worldKey)
                    && region.boundingBox().map(box -> box.contains(position)).orElse(true)
                    && region.contains(position)) {
                matches.add(region);
            }
        }
        return Collections.unmodifiableList(matches);
    }
}
