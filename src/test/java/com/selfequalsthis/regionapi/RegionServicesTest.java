package com.selfequalsthis.regionapi;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import java.util.Optional;

import org.junit.jupiter.api.Test;

class RegionServicesTest {

	@Test
	void clearRemovesOnlyTheActiveService() {
		final RegionService active = mock(RegionService.class);
		RegionServices.set(active);

		RegionServices.clear(mock(RegionService.class));
		assertEquals(Optional.of(active), RegionServices.get());

		RegionServices.clear(active);
		assertEquals(Optional.empty(), RegionServices.get());
	}
}
