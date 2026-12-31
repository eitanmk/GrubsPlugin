package com.selfequalsthis.grubsplugin.region;

import com.selfequalsthis.regionapi.RegionService;
import com.selfequalsthis.regionapi.RegionServices;
import net.minecraft.gametest.framework.GameTestHelper;
import org.spongepowered.api.ResourceKey;
import org.spongepowered.common.test.gametest.GameTest;
import org.spongepowered.common.test.gametest.GameTestAssertions;
import org.spongepowered.common.test.gametest.GameTestGroup;

@GameTestGroup("region_service")
public final class RegionServiceGameTests {

	@GameTest
	void providerIsRegisteredOnceTheServerHasStarted(final GameTestHelper helper) {
		final RegionService service = RegionServices.get().orElse(null);
		GameTestAssertions.assertTrue(helper, service != null, "there is no region service");

		final ResourceKey providerId = ResourceKey.of("grubsregions", "default");
		GameTestAssertions.assertTrue(helper,
				service.providers().stream().anyMatch(provider -> provider.id().equals(providerId)),
				"the GrubsRegions provider is not registered");
		helper.succeed();
	}
}
