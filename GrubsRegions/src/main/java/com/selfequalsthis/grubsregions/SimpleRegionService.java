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
import com.selfequalsthis.regionapi.RegionService;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.math.vector.Vector3d;

public final class SimpleRegionService implements RegionService {

    private final Map<ResourceKey, RegionProvider> providers = new ConcurrentHashMap<>();

    @Override
    public void registerProvider(RegionProvider provider) {
        this.providers.put(provider.id(), provider);
    }

    @Override
    public boolean unregisterProvider(ResourceKey providerId) {
        return this.providers.remove(providerId) != null;
    }

    @Override
    public Collection<RegionProvider> providers() {
        return Collections.unmodifiableCollection(this.providers.values());
    }

    @Override
    public Optional<Region> region(ResourceKey key) {
        for (RegionProvider provider : this.providers.values()) {
            Optional<Region> match = provider.region(key);
            if (match.isPresent()) {
                return match;
            }
        }
        return Optional.empty();
    }

    @Override
    public Collection<Region> regionsAt(ResourceKey worldKey, Vector3d position) {
        List<Region> matches = new ArrayList<>();
        for (RegionProvider provider : this.providers.values()) {
            matches.addAll(provider.regionsAt(worldKey, position));
        }
        return matches;
    }

    @Override
    public Collection<Region> regionsAt(ResourceKey worldKey, Vector3d position, ResourceKey providerId) {
        RegionProvider provider = this.providers.get(providerId);
        if (provider == null) {
            return Collections.emptyList();
        }
        return provider.regionsAt(worldKey, position);
    }
}
