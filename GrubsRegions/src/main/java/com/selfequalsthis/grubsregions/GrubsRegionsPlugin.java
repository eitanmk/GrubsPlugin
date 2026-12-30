package com.selfequalsthis.grubsregions;

import com.selfequalsthis.grubsregions.regions.CuboidRegion;
import com.selfequalsthis.regionapi.RegionServices;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.api.Server;
import org.spongepowered.api.event.Listener;
import org.spongepowered.api.event.lifecycle.StartedEngineEvent;
import org.spongepowered.api.util.AABB;
import org.spongepowered.plugin.builtin.jvm.Plugin;

@Plugin("grubsregions")
public final class GrubsRegionsPlugin {

    private static final ResourceKey PROVIDER_ID = ResourceKey.of("grubsregions", "default");
    private static final ResourceKey OVERWORLD = ResourceKey.of("minecraft", "overworld");

    private final SimpleRegionService regionService = new SimpleRegionService();
    private final GrubsRegionProvider selfProvider = new GrubsRegionProvider(PROVIDER_ID);

    @Listener
    public void onServerStarted(final StartedEngineEvent<Server> event) {
        this.selfProvider.addRegion(new CuboidRegion(
                ResourceKey.of("grubsregions", "spawn"),
                OVERWORLD,
                AABB.of(-32, -64, -32, 32, 320, 32)
        ));

        this.regionService.registerProvider(this.selfProvider);
        RegionServices.set(this.regionService);
    }
}
