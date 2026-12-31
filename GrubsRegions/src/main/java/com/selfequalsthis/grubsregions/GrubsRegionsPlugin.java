package com.selfequalsthis.grubsregions;

import com.selfequalsthis.grubsregions.regions.CuboidRegion;
import com.selfequalsthis.regionapi.RegionServices;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.Server;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.event.lifecycle.StartingEngineEvent;
import org.spongepowered.api.event.lifecycle.StoppingEngineEvent;
import org.spongepowered.api.util.AABB;
import org.spongepowered.plugin.builtin.jvm.Plugin;

// Has two separate roles: it provides the region service, which Sponge itself would do if the API became part of it,
// and it is a region provider like any other plugin could be.
@Plugin("grubsregions")
public final class GrubsRegionsPlugin {

    private static final ResourceKey PROVIDER_ID = ResourceKey.of("grubsregions", "default");
    private static final ResourceKey OVERWORLD = ResourceKey.of("minecraft", "overworld");

    private final SimpleRegionService regionService = new SimpleRegionService();
    private final GrubsRegionProvider selfProvider = new GrubsRegionProvider(PROVIDER_ID);

    // Service role: available before the server has started, so that providers can register in any order once it has
    @Listener
    public void onServerStarting(final StartingEngineEvent<Server> event) {
        RegionServices.set(this.regionService);
    }

    @Listener
    public void onServerStopping(final StoppingEngineEvent<Server> event) {
        RegionServices.clear(this.regionService);
    }

    // Provider role: only uses the region API, not the service above
    @Listener
    public void onServerStarted(final StartedEngineEvent<Server> event) {
        this.selfProvider.addRegion(new CuboidRegion(
                ResourceKey.of("grubsregions", "spawn"),
                OVERWORLD,
                AABB.of(-32, -64, -32, 32, 320, 32)
        ));

        RegionServices.get().orElseThrow().registerProvider(this.selfProvider);
    }
}
